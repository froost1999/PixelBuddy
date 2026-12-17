package com.king.buddy.core.needs

import com.king.buddy.core.float
import com.king.buddy.core.int
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.floor
import kotlin.math.sqrt

/** The buddy's stats. All values 0..100 except xp. Saved as a small JSON file. */
data class Needs(
    val energy: Float = 80f,
    val hunger: Float = 25f,
    val happiness: Float = 70f,
    val xp: Int = 0,
    val lastTickMs: Long = 0,
    val lastSeenMs: Long = 0,
    val lastPetXpMs: Long = 0,
    val morningDay: String = "",
) {
    val level: Int get() = NeedsMath.level(xp)

    fun toJson(): String = buildJsonObject {
        put("energy", energy); put("hunger", hunger); put("happiness", happiness); put("xp", xp)
        put("lastTickMs", lastTickMs); put("lastSeenMs", lastSeenMs); put("lastPetXpMs", lastPetXpMs)
        put("morningDay", morningDay)
    }.toString()

    companion object {
        fun fromJson(text: String?): Needs {
            val o = text?.let(::parseObject) ?: return Needs()
            val d = Needs()
            return Needs(
                energy = (o.float("energy") ?: d.energy).coerceIn(0f, 100f),
                hunger = (o.float("hunger") ?: d.hunger).coerceIn(0f, 100f),
                happiness = (o.float("happiness") ?: d.happiness).coerceIn(0f, 100f),
                xp = (o.int("xp") ?: 0).coerceAtLeast(0),
                lastTickMs = o.num("lastTickMs"),
                lastSeenMs = o.num("lastSeenMs"),
                lastPetXpMs = o.num("lastPetXpMs"),
                morningDay = o.str("morningDay") ?: "",
            )
        }

        private fun kotlinx.serialization.json.JsonObject.num(k: String): Long =
            (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() ?: 0L
    }
}

/** What's going on right now, for working out how the stats drift. */
data class TickContext(
    val nowMs: Long,
    val hour: Int,
    val minute: Int,
    val together: Boolean, // PC online and you're active
    val resting: Boolean,  // night, dark room, or bedside mode
)

object NeedsMath {
    const val HOUR_MS = 3_600_000L
    private const val MAX_GAP_MS = 24 * HOUR_MS
    const val MISSED_YOU_MS = 6 * HOUR_MS
    private const val PET_XP_COOLDOWN_MS = 1_500L

    fun level(xp: Int): Int = 1 + floor(sqrt(xp.coerceAtLeast(0) / 20.0)).toInt()
    fun xpForLevel(level: Int): Int = 20 * (level - 1) * (level - 1)

    /** 0..1 progress from the current level to the next. */
    fun levelProgress(xp: Int): Float {
        val l = level(xp)
        val lo = xpForLevel(l)
        val hi = xpForLevel(l + 1)
        return ((xp - lo).toFloat() / (hi - lo)).coerceIn(0f, 1f)
    }

    fun isMealTime(hour: Int, minute: Int): Boolean {
        val m = hour * 60 + minute
        return m in (12 * 60)..(14 * 60) || m in (19 * 60 + 30)..(21 * 60)
    }

    fun tick(n: Needs, c: TickContext): Needs {
        if (n.lastTickMs == 0L || c.nowMs <= n.lastTickMs) return n.copy(lastTickMs = maxOf(n.lastTickMs, c.nowMs))
        val h = (c.nowMs - n.lastTickMs).coerceAtMost(MAX_GAP_MS) / HOUR_MS.toFloat()
        val energyRate = if (c.resting) 12f else -4f
        val hungerRate = if (isMealTime(c.hour, c.minute)) 15f else 5f
        var happyRate = if (c.together) 2f else -3f
        if (n.hunger > 80f) happyRate -= 3f
        if (n.energy < 15f) happyRate -= 2f
        return n.copy(
            energy = (n.energy + energyRate * h).coerceIn(0f, 100f),
            hunger = (n.hunger + hungerRate * h).coerceIn(0f, 100f),
            happiness = (n.happiness + happyRate * h).coerceIn(0f, 100f),
            lastTickMs = c.nowMs,
            lastSeenMs = if (c.together) c.nowMs else n.lastSeenMs,
        )
    }

    fun pet(n: Needs, nowMs: Long): Needs {
        val xp = if (nowMs - n.lastPetXpMs >= PET_XP_COOLDOWN_MS) 1 else 0
        return n.copy(
            happiness = (n.happiness + 3f).coerceAtMost(100f),
            xp = n.xp + xp,
            lastPetXpMs = if (xp > 0) nowMs else n.lastPetXpMs,
        )
    }

    fun feed(n: Needs): Needs =
        n.copy(hunger = (n.hunger - 40f).coerceAtLeast(0f), happiness = (n.happiness + 5f).coerceAtMost(100f), xp = n.xp + 2)

    fun played(n: Needs, score: Int): Needs = n.copy(
        happiness = (n.happiness + score.coerceIn(0, 15)).coerceAtMost(100f),
        energy = (n.energy - 3f).coerceAtLeast(0f),
        xp = n.xp + score.coerceIn(0, 60),
    )

    fun focusDone(n: Needs): Needs =
        n.copy(xp = n.xp + 20, happiness = (n.happiness + 5f).coerceAtMost(100f), energy = (n.energy - 5f).coerceAtLeast(0f))

    fun addXp(n: Needs, amount: Int): Needs = n.copy(xp = n.xp + amount.coerceAtLeast(0))

    /** True when you were away long enough for a "missed you" greeting. */
    fun missedYou(n: Needs, nowMs: Long): Boolean = n.lastSeenMs > 0 && nowMs - n.lastSeenMs >= MISSED_YOU_MS
}
