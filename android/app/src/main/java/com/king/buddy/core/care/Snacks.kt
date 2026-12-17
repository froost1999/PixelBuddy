package com.king.buddy.core.care

import com.king.buddy.core.arr
import com.king.buddy.core.bool
import com.king.buddy.core.int
import com.king.buddy.core.obj
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import com.king.buddy.core.strings
import com.king.buddy.core.needs.Needs
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.random.Random

/**
 * Something to eat. Like a real rabbit's diet: hay and leafy greens are everyday food, while
 * carrots and fruit are sugary treats (a few a day). [fill] is how much hunger it takes away,
 * [joy] how much happier it makes the bunny.
 */
data class Snack(
    val id: String,
    val emoji: String,
    val name: String,
    val treat: Boolean,
    val fill: Float,
    val joy: Float,
    val xp: Int,
    val unlock: Int,
)

object Snacks {
    val ALL = listOf(
        Snack("hay", "🌾", "Hay", treat = false, fill = 35f, joy = 2f, xp = 2, unlock = 1),
        Snack("lettuce", "🥬", "Romaine", treat = false, fill = 28f, joy = 4f, xp = 2, unlock = 1),
        Snack("carrot", "🥕", "Carrot", treat = true, fill = 22f, joy = 8f, xp = 3, unlock = 1),
        Snack("strawberry", "🍓", "Strawberry", treat = true, fill = 16f, joy = 10f, xp = 3, unlock = 1),
        Snack("parsley", "🌿", "Parsley", treat = false, fill = 24f, joy = 5f, xp = 2, unlock = 2),
        Snack("apple", "🍎", "Apple slice", treat = true, fill = 18f, joy = 9f, xp = 3, unlock = 3),
        Snack("blueberry", "🫐", "Blueberries", treat = true, fill = 12f, joy = 10f, xp = 3, unlock = 4),
        Snack("banana", "🍌", "Banana bite", treat = true, fill = 18f, joy = 11f, xp = 3, unlock = 6),
        Snack("dandelion", "🌼", "Dandelion", treat = false, fill = 22f, joy = 7f, xp = 3, unlock = 8),
    )
    const val TREATS_PER_DAY = 3
    const val FULL_BELOW = 8f        // hunger under this: too full to eat
    const val FAV_TO_REVEAL = 3      // times you feed its favourite before it tells you

    fun byId(id: String?): Snack? = ALL.firstOrNull { it.id == id }
    fun available(level: Int): List<Snack> = ALL.filter { it.unlock <= level }

    fun newlyUnlocked(oldLevel: Int, newLevel: Int): List<String> =
        if (newLevel <= oldLevel) emptyList() else ALL.filter { it.unlock in (oldLevel + 1)..newLevel }.map { "${it.emoji} ${it.name}" }
}

/**
 * What the bunny thinks of its food. It has one secret favourite and one snack it's "meh"
 * about; you find the favourite by feeding it (it gets extra excited), and after a few
 * times it tells you.
 */
data class Pantry(
    val favourite: String? = null,
    val meh: String? = null,
    val favouriteKnown: Boolean = false,
    val favFeeds: Int = 0,
    val tried: Set<String> = emptySet(),
    val treatDay: String = "",
    val treatsToday: Int = 0,
    val fed: Map<String, Int> = emptyMap(),
) {
    fun toJson(): String = buildJsonObject {
        put("favourite", favourite); put("meh", meh); put("favouriteKnown", favouriteKnown); put("favFeeds", favFeeds)
        putJsonArray("tried") { tried.sorted().forEach { add(it) } }
        put("treatDay", treatDay); put("treatsToday", treatsToday)
        putJsonObject("fed") { fed.forEach { (k, v) -> put(k, v) } }
    }.toString()

    companion object {
        fun fromJson(text: String?): Pantry {
            val o = text?.let(::parseObject) ?: return Pantry()
            fun known(id: String?) = id?.takeIf { Snacks.byId(it) != null }
            return Pantry(
                favourite = known(o.str("favourite")),
                meh = known(o.str("meh")),
                favouriteKnown = o.bool("favouriteKnown") ?: false,
                favFeeds = (o.int("favFeeds") ?: 0).coerceAtLeast(0),
                tried = o.arr("tried")?.strings()?.filter { Snacks.byId(it) != null }?.toSet() ?: emptySet(),
                treatDay = o.str("treatDay") ?: "",
                treatsToday = (o.int("treatsToday") ?: 0).coerceIn(0, 99),
                fed = o.obj("fed")?.mapNotNull { (k, v) ->
                    (v as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.takeIf { it >= 0 && Snacks.byId(k) != null }?.let { k to it }
                }?.toMap() ?: emptyMap(),
            )
        }
    }
}

enum class FeedOutcome(val trigger: String) {
    YUM("fed"), FAVOURITE("fed_fav"), FOUND_FAVOURITE("fav_found"), MEH("fed_meh"),
    FULL("full"), TOO_MANY_TREATS("treat_limit"), LOCKED(""),
}

data class FeedResult(val outcome: FeedOutcome, val needs: Needs, val pantry: Pantry) {
    val ate: Boolean get() = outcome != FeedOutcome.FULL && outcome != FeedOutcome.TOO_MANY_TREATS && outcome != FeedOutcome.LOCKED
}

object Feeding {
    /** Gives the bunny its secret favourite and its "meh" snack the first time it's fed. */
    fun withTastes(p: Pantry, random: Random): Pantry {
        if (p.favourite != null && p.meh != null) return p
        val pool = Snacks.ALL.filter { it.id != "hay" }.map { it.id }
        val fav = p.favourite ?: pool[random.nextInt(pool.size)]
        val rest = pool.filter { it != fav }
        return p.copy(favourite = fav, meh = p.meh ?: rest[random.nextInt(rest.size)])
    }

    fun feed(n: Needs, p0: Pantry, snack: Snack, day: String, random: Random = Random.Default): FeedResult {
        if (snack.unlock > n.level) return FeedResult(FeedOutcome.LOCKED, n, p0)
        var p = withTastes(p0, random)
        if (p.treatDay != day) p = p.copy(treatDay = day, treatsToday = 0)
        if (n.hunger < Snacks.FULL_BELOW) return FeedResult(FeedOutcome.FULL, n, p)
        if (snack.treat && p.treatsToday >= Snacks.TREATS_PER_DAY) return FeedResult(FeedOutcome.TOO_MANY_TREATS, n, p)

        val fav = snack.id == p.favourite
        val meh = snack.id == p.meh
        val joy = when {
            fav -> snack.joy * 2f
            meh -> snack.joy * 0.4f
            else -> snack.joy
        }
        val fed = n.copy(
            hunger = (n.hunger - snack.fill).coerceAtLeast(0f),
            happiness = (n.happiness + joy).coerceAtMost(100f),
            xp = n.xp + snack.xp + if (fav) 2 else 0,
        )
        p = p.copy(
            tried = p.tried + snack.id,
            treatsToday = p.treatsToday + if (snack.treat) 1 else 0,
            fed = p.fed + (snack.id to ((p.fed[snack.id] ?: 0) + 1)),
            favFeeds = p.favFeeds + if (fav) 1 else 0,
        )
        val outcome = when {
            fav && !p.favouriteKnown && p.favFeeds >= Snacks.FAV_TO_REVEAL -> FeedOutcome.FOUND_FAVOURITE.also { p = p.copy(favouriteKnown = true) }
            fav -> FeedOutcome.FAVOURITE
            meh -> FeedOutcome.MEH
            else -> FeedOutcome.YUM
        }
        return FeedResult(outcome, fed, p)
    }
}
