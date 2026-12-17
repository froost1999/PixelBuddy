package com.king.buddy.core.settings

import kotlin.random.Random

/** The buddy's name: cleaning what you type, and cute suggestions for the 🎲 button. */
object Names {
    const val MAX = 16

    val SUGGESTIONS = listOf(
        "Mochi", "Boba", "Pudding", "Dango", "Nugget", "Biscuit", "Tofu", "Peanut", "Mimi", "Pompom",
        "Kiwi", "Sesame", "Taro", "Bubbles", "Noodle", "Muffin", "Sprinkles", "Cocoa", "Momo", "Kuma",
        "Bao", "Ladoo", "Jalebi", "Chiku", "Golu", "Pebble", "Maple", "Clover", "Marshmallow", "Toffee",
        "Pippin", "Waffles", "Sushi", "Button", "Cinnamon", "Honey", "Pickle", "Squishy", "Puff", "Bean",
    )

    /** Trims, collapses spaces, drops control characters, caps the length. Null if nothing is left. */
    fun clean(input: String): String? {
        val collapsed = input.filter { !it.isISOControl() }.trim().split(Regex("\\s+")).joinToString(" ")
        if (collapsed.isEmpty()) return null
        val cps = collapsed.codePoints().toArray()
        val cut = String(cps, 0, minOf(cps.size, MAX)).trim()
        val meaningful = cut.any { it.isLetterOrDigit() } ||
            cut.codePoints().anyMatch { Character.getType(it) == Character.OTHER_SYMBOL.toInt() } // emoji names are fine
        return if (meaningful) cut else null
    }

    fun random(random: Random = Random.Default, exclude: String? = null): String =
        SUGGESTIONS.filter { it != exclude }.random(random)

    fun suggestions(random: Random = Random.Default, count: Int = 8, exclude: String? = null): List<String> =
        SUGGESTIONS.filter { it != exclude }.shuffled(random).take(count)
}
