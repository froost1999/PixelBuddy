package com.king.buddy.core.diary

import com.king.buddy.core.care.Pantry
import com.king.buddy.core.care.Snacks
import java.time.LocalDate

/** A badge and how close you are to it ([have] of [need]). */
data class Badge(val id: String, val emoji: String, val name: String, val how: String, val have: Int, val need: Int) {
    val earned: Boolean get() = have >= need
    val progress: Float get() = (have.toFloat() / need).coerceIn(0f, 1f)
}

/**
 * Little achievements, all worked out from the diary (nothing extra is stored), so they
 * also appear for days that happened before this version.
 */
object Badges {
    fun all(days: Map<String, DayView>, level: Int, pantry: Pantry): List<Badge> {
        val logs = days.values.mapNotNull { it.buddy }
        val pets = logs.sumOf { it.pets }
        val sessions = logs.sumOf { it.focus }
        val focusSec = logs.sumOf { it.focusSec }
        val bestDayFocus = logs.maxOfOrNull { it.focus } ?: 0
        fun bestHabit(id: String) = logs.maxOfOrNull { it.habits[id] ?: 0 } ?: 0
        val rated = logs.count { it.myMood != null }
        val longestFocus = longestStreak(days) { (it.buddy?.focus ?: 0) > 0 || (it.buddy?.focusSec ?: 0) >= 25 * 60 }
        val longestTogether = longestStreak(days) { it.activity.activeSec >= 30 * 60 }
        val early = days.values.count { (it.activity.first ?: 9999) < 7 * 60 }
        val late = days.values.count { (it.activity.last ?: -1) >= 23 * 60 + 30 }
        val tagged = logs.flatMap { it.focusTags.keys }.toSet().size

        return listOf(
            Badge("first_pet", "🫶", "First pet", "Pet your bunny once", pets, 1),
            Badge("cuddle_bug", "💞", "Cuddle bug", "100 pets", pets, 100),
            Badge("bestie", "💖", "Besties", "1,000 pets", pets, 1000),
            Badge("first_focus", "🍅", "First focus", "Finish a focus session", sessions, 1),
            Badge("deep_diver", "🧠", "Deep diver", "4 focus sessions in one day", bestDayFocus, 4),
            Badge("ten_hours", "⏳", "Ten hours", "10 hours of focus in total", focusSec / 3600, 10),
            Badge("streak3", "🔥", "On a roll", "Focus 3 days in a row", longestFocus, 3),
            Badge("streak7", "🏆", "Unstoppable", "Focus 7 days in a row", longestFocus, 7),
            Badge("tagger", "🏷️", "Organised", "Focus on 3 different tags", tagged, 3),
            Badge("hydrated", "💧", "Hydration hero", "8 glasses of water in a day", bestHabit("water"), 8),
            Badge("bendy", "🧘", "Bendy", "5 stretches in a day", bestHabit("stretch"), 5),
            Badge("walker", "🚶", "Step it up", "3 walks in a day", bestHabit("walk"), 3),
            Badge("explorer", "🥕", "Snack explorer", "Try every snack", pantry.tried.size, Snacks.ALL.size),
            Badge("favourite", "⭐", "I know you", "Find its favourite snack", if (pantry.favouriteKnown) 1 else 0, 1),
            Badge("binky", "🐇", "Binky!", "See a happy binky jump", logs.sumOf { it.binkies }, 1),
            Badge("flop", "🫠", "Trust flop", "Pet it until it flops over", logs.sumOf { it.flops }, 1),
            Badge("diarist", "📔", "Dear diary", "Rate 7 of your days", rated, 7),
            Badge("week_together", "📅", "Week together", "7 days in a row at the PC together", longestTogether, 7),
            Badge("early_bird", "🌅", "Early bird", "At the PC before 7:00", early, 1),
            Badge("night_owl", "🦉", "Night owl", "Still at the PC after 23:30", late, 1),
            Badge("level5", "🎖️", "Level 5", "Reach level 5", level, 5),
            Badge("level10", "🌟", "Level 10", "Reach level 10", level, 10),
        )
    }

    /** The longest run of consecutive dates where [ok] holds, anywhere in the diary. */
    fun longestStreak(days: Map<String, DayView>, ok: (DayView) -> Boolean): Int {
        val good = days.values.filter(ok).mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }.toSortedSet()
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in good) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            best = maxOf(best, run)
            prev = d
        }
        return best
    }
}
