package com.king.buddy.core.diary

import com.king.buddy.core.brain.RuleEngine
import com.king.buddy.core.engine.Lines
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Numbers and series for the diary screen. Which app counts as "coding" etc. comes from
 * the same editable groups the mood rules use, so editing a group re-sorts old days too.
 */
object DiaryStats {
    /** Display order, and the fixed colour slot each category always gets. */
    val CATEGORIES = listOf("coding", "browsing", "writing", "meeting", "gaming", "music", "other")
    /** Which group wins when an app is in several (same idea as the rule order). */
    private val PRECEDENCE = listOf("meeting", "gaming", "coding", "writing", "music", "browsing")
    val LABELS = mapOf(
        "coding" to "Coding", "browsing" to "Browsing", "writing" to "Writing", "meeting" to "Meetings",
        "gaming" to "Gaming", "music" to "Music", "other" to "Other",
    )

    fun category(app: String, groups: Map<String, List<String>>): String =
        PRECEDENCE.firstOrNull { RuleEngine.appMatches(app, groups[it] ?: emptyList()) } ?: "other"

    /** Seconds per category, in [CATEGORIES] order, zeros included. */
    fun categories(a: Activity, groups: Map<String, List<String>>): Map<String, Int> {
        val out = CATEGORIES.associateWith { 0 }.toMutableMap()
        a.apps.forEach { (app, sec) -> val c = category(app, groups); out[c] = out.getValue(c) + sec }
        return out
    }

    fun hourly(a: Activity): List<Int> = a.hours.map { it.values.sum() }

    fun topAppOfHour(a: Activity, hour: Int): String? =
        a.hours.getOrNull(hour)?.maxByOrNull { it.value }?.key?.let(Lines::friendlyApp)

    /** Top [n] apps by time (friendly names), with the rest folded into "Other". */
    fun topApps(a: Activity, n: Int = 6): List<Pair<String, Int>> {
        val sorted = a.apps.entries.sortedByDescending { it.value }
        val top = sorted.take(n).map { Lines.friendlyApp(it.key) to it.value }
        val rest = sorted.drop(n).sumOf { it.value }
        return if (rest > 0) top + ("Other" to rest) else top
    }

    fun topMoods(log: BuddyLog?, n: Int = 6): List<Pair<String, Int>> =
        log?.moods?.entries?.sortedByDescending { it.value }?.take(n)?.map { it.key to it.value } ?: emptyList()

    // ------------------------------------------------------------------ metrics per day
    fun activeMin(d: DayView): Float = d.activity.activeSec / 60f
    fun focus(d: DayView): Float = (d.buddy?.focus ?: 0).toFloat()
    fun sleepH(d: DayView): Float? = d.buddy?.sleepSec?.takeIf { it > 0 }?.let { it / 3600f }
    fun myMood(d: DayView): Float? = d.buddy?.myMood?.toFloat()
    fun keys(d: DayView): Float = d.activity.keys.toFloat()
    fun songs(d: DayView): Float = d.activity.songs.toFloat()
    fun pets(d: DayView): Float = (d.buddy?.pets ?: 0).toFloat()
    fun focusMin(d: DayView): Float = (d.buddy?.focusSec ?: 0) / 60f
    fun habit(id: String): (DayView) -> Float = { d -> (d.buddy?.habits?.get(id) ?: 0).toFloat() }

    // ------------------------------------------------------------------ focus tags
    /** Focus seconds per tag over [dates], biggest first. */
    fun focusByTag(days: Map<String, DayView>, dates: List<LocalDate>): List<Pair<String, Int>> {
        val out = HashMap<String, Int>()
        dates.forEach { date -> days[date.toString()]?.buddy?.focusTags?.forEach { (t, s) -> out[t] = (out[t] ?: 0) + s } }
        return out.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }

    /**
     * The tags that get their own colour in a chart, in a fixed order (your tag list's order, so
     * a tag keeps its colour on every chart and when you filter), at most [max]; the rest fold into "Other".
     */
    fun chartTags(yourTags: List<String>, used: Collection<String>, max: Int = 6): List<String> {
        val ordered = yourTags.filter { it in used } + used.filter { it !in yourTags }.sorted()
        return ordered.take(max)
    }

    /** Minutes per chart tag (plus "Other" last) for each date. */
    fun tagStacks(days: Map<String, DayView>, dates: List<LocalDate>, tags: List<String>): List<List<Float>> =
        dates.map { date ->
            val m = days[date.toString()]?.buddy?.focusTags ?: emptyMap()
            tags.map { (m[it] ?: 0) / 60f } + (m.filterKeys { it !in tags }.values.sum() / 60f)
        }

    // ------------------------------------------------------------------ year in pixels
    /** What a Year-in-Pixels square shows. */
    enum class PixelMetric(val label: String) { MOOD("😊 My mood"), FOCUS("🍅 Focus"), TOGETHER("⏱ Together"), HABITS("💧 Habits") }

    /**
     * One day's square: null = no page that day, 0 = a page but nothing of this, else a level.
     * Mood uses your 1..5 rating; the others are 1..4 steps of a single colour.
     */
    fun pixel(d: DayView?, metric: PixelMetric): Int? {
        d ?: return null
        val b = d.buddy
        return when (metric) {
            PixelMetric.MOOD -> b?.myMood
            PixelMetric.FOCUS -> steps(((b?.focusSec ?: 0) / 60), 30, 60, 120).takeIf { b != null || d.hasAnything }
            PixelMetric.TOGETHER -> steps(d.activity.activeSec / 60, 60, 180, 360).takeIf { d.hasAnything }
            PixelMetric.HABITS -> steps(b?.habits?.values?.sum() ?: 0, 4, 8, 12).takeIf { b != null }
        }
    }

    private fun steps(v: Int, a: Int, b: Int, c: Int): Int = when {
        v <= 0 -> 0
        v < a -> 1
        v < b -> 2
        v < c -> 3
        else -> 4
    }

    fun pixelLegend(metric: PixelMetric): List<String> = when (metric) {
        PixelMetric.MOOD -> listOf("😫", "😕", "😐", "🙂", "😄")
        PixelMetric.FOCUS -> listOf("<30m", "30m+", "1h+", "2h+")
        PixelMetric.TOGETHER -> listOf("<1h", "1h+", "3h+", "6h+")
        PixelMetric.HABITS -> listOf("1–3", "4–7", "8–11", "12+")
    }

    fun series(days: Map<String, DayView>, dates: List<LocalDate>, metric: (DayView) -> Float?): List<Float?> =
        dates.map { date -> days[date.toString()]?.let(metric) }

    /** Mean of the days that have a value (null if none). */
    fun average(values: List<Float?>): Float? = values.filterNotNull().takeIf { it.isNotEmpty() }?.average()?.toFloat()

    /** Today's value against the average of the 7 days before it. */
    fun deltaVsWeek(days: Map<String, DayView>, today: LocalDate, metric: (DayView) -> Float?): Float? {
        val now = days[today.toString()]?.let(metric) ?: return null
        val before = DiaryDates.range(today.minusDays(1), 7).mapNotNull { days[it.toString()]?.let(metric) }
        if (before.isEmpty()) return null
        return now - before.average().toFloat()
    }

    /** Days in a row (ending today, or yesterday if today doesn't count yet) where [ok] holds. */
    fun streak(days: Map<String, DayView>, today: LocalDate, ok: (DayView) -> Boolean): Int {
        fun good(d: LocalDate) = days[d.toString()]?.let(ok) ?: false
        var d = if (good(today)) today else today.minusDays(1)
        var n = 0
        while (good(d) && n < 3650) { n++; d = d.minusDays(1) }
        return n
    }

    /** Seconds per category for each date (for the stacked week/month chart). */
    fun categoryStacks(days: Map<String, DayView>, dates: List<LocalDate>, groups: Map<String, List<String>>): List<Map<String, Int>> =
        dates.map { date -> days[date.toString()]?.let { categories(it.activity, groups) } ?: CATEGORIES.associateWith { 0 } }

    // ------------------------------------------------------------------ formatting
    fun duration(sec: Int): String {
        val m = (sec / 60f).roundToInt()
        return when {
            m < 1 -> if (sec > 0) "<1 min" else "0 min"
            m < 60 -> "$m min"
            m % 60 == 0 -> "${m / 60} h"
            else -> "${m / 60} h ${m % 60} min"
        }
    }

    fun compact(n: Int): String = when {
        n >= 1_000_000 -> "%.1fM".format(Locale.US, n / 1_000_000f).replace(".0M", "M")
        n >= 10_000 -> "${(n / 1000f).roundToInt()}K"
        n >= 1_000 -> "%.1fK".format(Locale.US, n / 1000f).replace(".0K", "K")
        else -> n.toString()
    }

    fun clock(minuteOfDay: Int): String = "%02d:%02d".format(Locale.US, minuteOfDay / 60, minuteOfDay % 60)

    // ------------------------------------------------------------------ export
    private fun quote(text: String): String = "\"" + text.replace("\"", "\"\"").replace("\n", " ") + "\""

    fun csv(days: List<DayView>, groups: Map<String, List<String>>): String {
        val cats = CATEGORIES.map { "${it}_min" }
        val header = listOf("date", "active_min") + cats + listOf(
            "keys", "songs", "focus_sessions", "focus_min", "pets", "feeds", "games", "best_game",
            "builds_passed", "builds_failed", "tests_passed", "tests_failed", "downloads", "sleep_h",
            "my_mood", "xp_gained", "first_active", "last_active", "from_pc",
            "water", "stretch", "walk", "snacks", "focus_tags", "binkies", "flops", "note",
        )
        val rows = days.sortedBy { it.date }.map { d ->
            val a = d.activity
            val b = d.buddy
            val c = categories(a, groups)
            fun min(sec: Int) = (sec / 60f).roundToInt().toString()
            listOf(d.date, min(a.activeSec)) + CATEGORIES.map { min(c.getValue(it)) } + listOf(
                a.keys.toString(), a.songs.toString(), (b?.focus ?: 0).toString(), min(b?.focusSec ?: 0),
                (b?.pets ?: 0).toString(), (b?.feeds ?: 0).toString(), (b?.games ?: 0).toString(), (b?.bestGame ?: 0).toString(),
                a.hook("build", "pass").toString(), a.hook("build", "fail").toString(),
                a.hook("test", "pass").toString(), a.hook("test", "fail").toString(), a.downloads.toString(),
                b?.sleepSec?.takeIf { it > 0 }?.let { "%.2f".format(Locale.US, it / 3600f) } ?: "",
                b?.myMood?.toString() ?: "", (b?.xpGained ?: 0).toString(),
                a.first?.let(::clock) ?: "", a.last?.let(::clock) ?: "", if (d.fromPc) "1" else "0",
                (b?.habits?.get("water") ?: 0).toString(), (b?.habits?.get("stretch") ?: 0).toString(), (b?.habits?.get("walk") ?: 0).toString(),
                quote(b?.snacks?.entries?.joinToString("; ") { "${it.key} ${it.value}" } ?: ""),
                quote(b?.focusTags?.entries?.joinToString("; ") { "${it.key} ${min(it.value)}m" } ?: ""),
                (b?.binkies ?: 0).toString(), (b?.flops ?: 0).toString(),
                quote(b?.note ?: ""),
            )
        }
        return (listOf(header) + rows).joinToString("\n") { it.joinToString(",") } + "\n"
    }
}
