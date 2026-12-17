package com.king.buddy.core.skins

import com.king.buddy.core.arr
import com.king.buddy.core.bool
import com.king.buddy.core.float
import com.king.buddy.core.int
import com.king.buddy.core.obj
import com.king.buddy.core.parseColor
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Looks are data too: each bunny coat picks its fur colour and ear style, outfits pick a hat shape. */
data class Species(
    val id: String,
    val name: String,
    val unlock: Int,
    val ears: String,
    val tail: String,
    val inner: Long,
    val nose: Long?,          // null = no nose (kawaii faces often skip it)
    val tint: Long?,
    val tintAmount: Float,
    val whiskers: Boolean,
) {
    companion object {
        val BUNNY = Species("snow", "Snow bun", 1, "bunny", "puff", 0xFFFFB7C9L, 0xFFFF8FABL, 0xFFFFF4EFL, 0.9f, false)
    }
}

data class Season(val months: Set<Int>, val fromDay: Int? = null, val toDay: Int? = null) {
    fun contains(month: Int, day: Int): Boolean =
        month in months && (fromDay == null || day >= fromDay) && (toDay == null || day <= toDay)
}

data class Outfit(val id: String, val name: String, val unlock: Int, val type: String, val color: Long, val season: Season?)

data class SkinPack(val species: List<Species>, val outfits: List<Outfit>) {
    /** Later packs replace entries with the same id and add new ones. */
    fun merge(other: SkinPack): SkinPack {
        fun <T> mergeBy(a: List<T>, b: List<T>, id: (T) -> String): List<T> {
            val map = LinkedHashMap<String, T>()
            a.forEach { map[id(it)] = it }
            b.forEach { map[id(it)] = it }
            return map.values.toList()
        }
        return SkinPack(mergeBy(species, other.species) { it.id }, mergeBy(outfits, other.outfits) { it.id })
    }

    companion object {
        val EMPTY = SkinPack(listOf(Species.BUNNY), emptyList())
    }
}

object Skins {
    val EARS = setOf("bunny", "lop")
    val TAILS = setOf("puff", "none")
    val OUTFITS = setOf("bow", "clip", "sprout", "flower", "beanie", "strawberry", "scarf", "crown", "wizard", "santa", "party", "witch")
    const val AUTO = "auto"
    const val NONE = "none"

    fun parse(text: String): Pair<SkinPack?, List<String>> {
        val root = parseObject(text) ?: return null to listOf("Not valid JSON")
        val w = mutableListOf<String>()
        val species = root.arr("species")?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val ears = o.str("ears")?.takeIf { it in EARS } ?: "bunny".also { w += "species $id: unknown ears, using bunny ears" }
            val tail = o.str("tail")?.takeIf { it in TAILS } ?: "puff".also { w += "species $id: unknown tail" }
            Species(
                id = id, name = o.str("name") ?: id, unlock = (o.int("unlock") ?: 1).coerceAtLeast(1),
                ears = ears, tail = tail,
                inner = parseColor(o.str("inner")) ?: 0xFFFF9EB5L,
                nose = parseColor(o.str("nose")),
                tint = parseColor(o.str("tint")),
                tintAmount = (o.float("tintAmount") ?: 0f).coerceIn(0f, 1f),
                whiskers = o.bool("whiskers") ?: false,
            )
        }.orEmpty()
        val outfits = root.arr("outfits")?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val type = o.str("type")
            if (type !in OUTFITS) {
                w += "outfit $id: unknown type '$type', skipped"
                return@mapNotNull null
            }
            Outfit(
                id = id, name = o.str("name") ?: id, unlock = (o.int("unlock") ?: 1).coerceAtLeast(1),
                type = type!!, color = parseColor(o.str("color")) ?: 0xFFFF5C8AL,
                season = o.obj("season")?.let { s ->
                    Season(
                        months = s.arr("months")?.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }?.toSet()
                            ?: emptySet(),
                        fromDay = s.int("fromDay"), toDay = s.int("toDay"),
                    )
                },
            )
        }.orEmpty()
        return SkinPack(species, outfits) to w
    }

    fun speciesFor(pack: SkinPack, selected: String, level: Int): Species =
        pack.species.firstOrNull { it.id == selected && level >= it.unlock }
            ?: pack.species.firstOrNull { it.unlock <= 1 } ?: Species.BUNNY

    fun available(o: Outfit, level: Int, month: Int, day: Int): Boolean =
        level >= o.unlock && (o.season == null || o.season.contains(month, day))

    /** "auto" wears whatever is in season (a Santa hat in December); otherwise the chosen outfit if allowed. */
    fun outfitFor(pack: SkinPack, selected: String, level: Int, month: Int, day: Int): Outfit? = when (selected) {
        NONE -> null
        AUTO -> pack.outfits.firstOrNull { it.season != null && available(it, level, month, day) }
        else -> pack.outfits.firstOrNull { it.id == selected && available(it, level, month, day) }
    }

    /**
     * Fur colour: the coat's own colour with a hint of the mood's colour mixed in (the mood
     * mainly shows in the face, the ears and the glow behind), lifted toward white so
     * mixed hues stay pastel, not muddy.
     */
    fun bodyColor(mood: Long, species: Species): Long {
        val tint = species.tint ?: return mood
        val t = species.tintAmount
        fun ch(c: Long, shift: Int) = ((c shr shift) and 0xFF).toFloat()
        fun mix(shift: Int): Long {
            val mixed = ch(mood, shift) + (ch(tint, shift) - ch(mood, shift)) * t
            val pastel = mixed + (255f - mixed) * 0.12f
            return pastel.toLong().coerceIn(0, 255) shl shift
        }
        return (0xFFL shl 24) or mix(16) or mix(8) or mix(0)
    }

    /** Names of species/outfits that a level-up just unlocked (seasonal ones aren't "unlocks"). */
    fun newlyUnlocked(pack: SkinPack, oldLevel: Int, newLevel: Int): List<String> {
        if (newLevel <= oldLevel) return emptyList()
        val range = (oldLevel + 1)..newLevel
        return pack.species.filter { it.unlock in range }.map { it.name } +
            pack.outfits.filter { it.season == null && it.unlock in range }.map { it.name }
    }
}
