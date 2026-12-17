package com.king.buddy.core.diary

import com.king.buddy.core.care.Snacks
import java.time.LocalDate

/** The numbers on the shareable "our week" card: the 7 days ending on [to]. */
data class WeekRecap(
    val from: LocalDate,
    val to: LocalDate,
    val togetherSec: Int,
    val focusSec: Int,
    val sessions: Int,
    val tags: List<Pair<String, Int>>,
    val moods: List<Int?>,
    val pets: Int,
    val feeds: Int,
    val topSnack: String?,
    val habits: Map<String, Int>,
    val topApp: Pair<String, Int>?,
    val bestDay: LocalDate?,
    val songs: Int,
    val keys: Int,
    val binkies: Int,
) {
    val avgMood: Float? get() = moods.filterNotNull().takeIf { it.isNotEmpty() }?.average()?.toFloat()
    val empty: Boolean get() = togetherSec == 0 && focusSec == 0 && pets == 0 && habits.isEmpty() && moods.all { it == null }
}

object WeekRecaps {
    fun of(days: Map<String, DayView>, to: LocalDate): WeekRecap {
        val dates = DiaryDates.range(to, 7)
        val views = dates.map { days[it.toString()] }
        val logs = views.mapNotNull { it?.buddy }
        val apps = HashMap<String, Int>()
        views.filterNotNull().forEach { v -> v.activity.apps.forEach { (a, s) -> apps[a] = (apps[a] ?: 0) + s } }
        val snacks = HashMap<String, Int>()
        logs.forEach { l -> l.snacks.forEach { (k, n) -> snacks[k] = (snacks[k] ?: 0) + n } }
        val habits = HashMap<String, Int>()
        logs.forEach { l -> l.habits.forEach { (k, n) -> habits[k] = (habits[k] ?: 0) + n } }
        val best = dates.zip(views).filter { (it.second?.activity?.activeSec ?: 0) > 0 }.maxByOrNull { it.second!!.activity.activeSec }?.first
        return WeekRecap(
            from = dates.first(), to = to,
            togetherSec = views.sumOf { it?.activity?.activeSec ?: 0 },
            focusSec = logs.sumOf { it.focusSec },
            sessions = logs.sumOf { it.focus },
            tags = DiaryStats.focusByTag(days, dates).take(4),
            moods = views.map { it?.buddy?.myMood },
            pets = logs.sumOf { it.pets },
            feeds = logs.sumOf { it.feeds },
            topSnack = snacks.maxByOrNull { it.value }?.key,
            habits = habits,
            topApp = apps.maxByOrNull { it.value }?.let { com.king.buddy.core.engine.Lines.friendlyApp(it.key) to it.value },
            bestDay = best,
            songs = views.sumOf { it?.activity?.songs ?: 0 },
            keys = views.sumOf { it?.activity?.keys ?: 0 },
            binkies = logs.sumOf { it.binkies },
        )
    }

    /** One warm sentence for the top of the card, about the week's biggest thing. */
    fun headline(r: WeekRecap, name: String): String {
        val tag = r.tags.firstOrNull()
        return when {
            r.empty -> "A quiet week. $name saved you a spot 🐰"
            r.focusSec >= 3600 && tag != null -> "We focused ${DiaryStats.duration(r.focusSec)} this week, mostly ${tag.first}!"
            r.focusSec >= 3600 -> "We focused ${DiaryStats.duration(r.focusSec)} this week!"
            r.togetherSec >= 3600 -> "${DiaryStats.duration(r.togetherSec)} side by side this week 💕"
            r.pets >= 20 -> "${r.pets} pets this week. $name is the happiest bunny 🥰"
            (r.habits["water"] ?: 0) >= 10 -> "${r.habits["water"]} glasses of water this week 💧"
            else -> "Little by little, a lovely week ✨"
        }
    }

    fun snackLabel(id: String?): String? = Snacks.byId(id)?.let { "${it.emoji} ${it.name}" }
}
