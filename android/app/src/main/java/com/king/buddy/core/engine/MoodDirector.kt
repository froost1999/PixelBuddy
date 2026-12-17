package com.king.buddy.core.engine

import com.king.buddy.core.brain.Brain
import com.king.buddy.core.brain.MoodDef
import com.king.buddy.core.brain.RuleEngine
import com.king.buddy.core.brain.Signals
import com.king.buddy.core.protocol.Incoming
import kotlin.random.Random

data class Frame(val mood: MoodDef, val baseMoodId: String, val line: String, val reaction: String?)

private data class ActiveReaction(val trigger: String, val mood: String, val line: String, val untilMs: Long)
private data class Narration(val line: String, val untilMs: Long)

object Lines {
    // Both braces escaped: Android's regex engine (ICU) rejects a bare "}", unlike desktop Java.
    private val VAR = Regex("\\{(\\w+)\\}")
    private val FRIENDLY = mapOf(
        "code" to "VS Code", "studio64" to "Android Studio", "idea64" to "IntelliJ", "chrome" to "Chrome",
        "msedge" to "Edge", "firefox" to "Firefox", "winword" to "Word", "excel" to "Excel",
        "powerpnt" to "PowerPoint", "ms-teams" to "Teams", "teams" to "Teams", "spotify" to "Spotify",
        "windowsterminal" to "Terminal", "explorer" to "Explorer", "obsidian" to "Obsidian", "zoom" to "Zoom",
    )
    private val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    /**
     * Fills "{name}" style slots: from [vars] first, then a random word from [pools]
     * ("{love}" -> "💕"), and anything unknown becomes empty. Pool words can use vars too.
     */
    fun fill(template: String, vars: Map<String, String>, pools: Map<String, List<String>> = emptyMap(), random: Random = Random.Default): String {
        fun pass(t: String, allowPools: Boolean): String = VAR.replace(t) { m ->
            val key = m.groupValues[1]
            vars[key] ?: pools[key]?.takeIf { allowPools && it.isNotEmpty() }?.let { it[random.nextInt(it.size)] } ?: ""
        }
        return pass(pass(template, true), false).replace(Regex("  +"), " ").trim()
    }

    fun friendlyApp(app: String): String {
        val a = RuleEngine.normalizeApp(app)
        if (a.isEmpty()) return "Desktop"
        return FRIENDLY[a] ?: a.replaceFirstChar { it.uppercase() }
    }

    fun partOfDay(hour: Int): String = when (hour) {
        in 5..11 -> "morning"
        in 12..16 -> "afternoon"
        in 17..21 -> "evening"
        else -> "night"
    }

    /** 1 = Monday .. 7 = Sunday (java.time's numbering). */
    fun weekday(dayOfWeek: Int): String = DAYS[(dayOfWeek - 1).coerceIn(0, 6)]

    /** Which "linesWhen" moments apply now, e.g. {"evening", "friday", "rain"}. */
    fun context(hour: Int, dayOfWeek: Int, weather: String?, tempC: Float?): Set<String> = buildSet {
        add(partOfDay(hour))
        if (dayOfWeek >= 6) add("weekend")
        if (dayOfWeek == 1) add("monday")
        if (dayOfWeek == 5) add("friday")
        if (weather in setOf("rain", "drizzle", "storm")) add("rain")
        if (weather == "snow") add("snow")
        if (tempC != null && tempC >= 32f) add("hot")
        if (tempC != null && tempC <= 8f) add("cold")
    }

    /** The slots every line can use, whatever triggered it. */
    fun baseVars(name: String, hour: Int, dayOfWeek: Int): Map<String, String> =
        mapOf("name" to name, "partOfDay" to partOfDay(hour), "weekday" to weekday(dayOfWeek))
}

/**
 * A shuffled deck of lines: every line comes up once before any repeats, and a new deck
 * never starts with the line you just saw. Keeps the bunny from saying the same thing twice.
 */
class LineBag(private val random: Random) {
    private var deck: List<String> = emptyList()
    private var order = ArrayDeque<Int>()
    private var last: String? = null

    fun next(lines: List<String>, avoid: String? = null): String {
        if (lines.isEmpty()) return "…"
        if (lines != deck) {
            deck = lines
            order.clear()
        }
        if (order.isEmpty()) {
            val idx = lines.indices.shuffled(random).toMutableList()
            if (idx.size > 1 && lines[idx.first()] == last) idx.add(idx.removeAt(0))
            order.addAll(idx)
        }
        var pick = lines[order.removeFirst()]
        if (pick == avoid && order.isNotEmpty()) {
            val again = lines[order.removeFirst()]
            order.addLast(lines.indexOf(pick))
            pick = again
        }
        last = pick
        return pick
    }
}

object Triggers {
    const val PET = "pet"; const val SHAKE = "shake"; const val NOTIFICATION = "notification"
    const val DOWNLOAD = "download"; const val CALENDAR = "calendar"; const val MISSED_YOU = "missed_you"
    const val LEVEL_UP = "level_up"; const val UNLOCK = "unlock"; const val SMART = "smart"
    const val MORNING = "morning"; const val FED = "fed"; const val PLUGGED = "plugged"
    const val FOCUS_DONE = "focus_done"; const val BREAK_DONE = "break_done"
    const val ALARM = "alarm"; const val HELLO = "hello"; const val RENAMED = "renamed"
    const val RECAP = "recap"; const val FLOP = "flop"; const val STROKE = "stroke"
    const val FED_FAV = "fed_fav"; const val FAV_FOUND = "fav_found"; const val FED_MEH = "fed_meh"
    const val FULL = "full"; const val TREAT_LIMIT = "treat_limit"; const val FOCUS_LOGGED = "focus_logged"
    const val HABIT_DONE = "habit_done"; const val GOAL_DONE = "habit_goal"
    fun habit(id: String) = "habit_$id"

    /** Every trigger the app can fire. The default rules.json must define each (unit-tested). */
    val ALL = setOf(
        PET, "pet_head", "pet_ears", "pet_belly", "pet_cheek", SHAKE, NOTIFICATION,
        "build_pass", "build_fail", "test_pass", "test_fail", "task_done", "ping", DOWNLOAD,
        "eyes", "water", "posture", CALENDAR, MISSED_YOU, LEVEL_UP, UNLOCK, SMART, MORNING, FED, PLUGGED,
        FOCUS_DONE, BREAK_DONE, ALARM, HELLO, RENAMED, RECAP,
        "pet_nose", "pet_tail", FLOP, STROKE, FED_FAV, FAV_FOUND, FED_MEH, FULL, TREAT_LIMIT, FOCUS_LOGGED,
        "habit_water", "habit_stretch", "habit_walk", HABIT_DONE, GOAL_DONE,
    )

    fun forHook(h: Incoming.Hook): String = when {
        h.kind == "ping" -> "ping"
        h.kind == "task" -> "task_done"
        h.status == "pass" -> "${h.kind}_pass"
        h.status == "fail" -> "${h.kind}_fail"
        else -> "task_done"
    }
}

/**
 * Decides what the buddy shows: a short-lived reaction (petting, a build result, a
 * notification…) wins over a bit of narration (what it's doing: "*washes face*"), which
 * wins over the rule-based mood. Mood lines rotate every [rotateMs], drawn from shuffled
 * decks so they don't repeat, with extra lines for the time of day, weekday and weather.
 */
class MoodDirector(private val random: Random = Random.Default, private val rotateMs: Long = 9_000) {
    private var reaction: ActiveReaction? = null
    private var narration: Narration? = null
    private var lastMood: String? = null
    private var lineAt = 0L
    private var line = ""
    private var shown: String? = null
    private val bags = HashMap<String, LineBag>()

    val reacting: String? get() = reaction?.trigger

    private fun bag(key: String) = bags.getOrPut(key) { LineBag(random) }

    fun react(brain: Brain, trigger: String, vars: Map<String, String>, nowMs: Long, context: Set<String> = emptySet()): Boolean {
        val r = brain.reactions[trigger] ?: return false
        val template = bag("r:$trigger").next(r.linesFor(context), avoid = shown)
        val text = Lines.fill(template, vars, brain.pools, random)
        reaction = ActiveReaction(trigger, r.mood, text, nowMs + (r.seconds * 1000).toLong())
        shown = text
        return true
    }

    /** A line about what the bunny is doing by itself, shown for [ms] without changing its mood. */
    fun narrate(brain: Brain, act: String, vars: Map<String, String>, nowMs: Long, ms: Long): Boolean {
        val lines = brain.acts[act] ?: return false
        val text = Lines.fill(bag("a:$act").next(lines, avoid = shown), vars, brain.pools, random)
        narration = Narration(text, nowMs + ms)
        shown = text
        return true
    }

    fun clearReaction() {
        reaction = null
    }

    fun frame(
        brain: Brain,
        s: Signals,
        name: String,
        personality: String,
        nowMs: Long,
        context: Set<String> = emptySet(),
        vars: Map<String, String> = emptyMap(),
    ): Frame {
        val base = RuleEngine.evaluate(brain, s)
        val r = reaction
        if (r != null) {
            if (nowMs < r.untilMs) return Frame(brain.mood(r.mood), base, r.line, r.trigger)
            reaction = null
        }
        val mood = brain.mood(base)
        val n = narration
        if (n != null) {
            if (nowMs < n.untilMs) return Frame(mood, base, n.line, null)
            narration = null
            lineAt = 0L // pick a fresh mood line after the narration
        }
        val lines = mood.linesFor(personality, context)
        if (base != lastMood || line.isEmpty() || lineAt == 0L || nowMs - lineAt >= rotateMs) {
            lastMood = base
            lineAt = nowMs
            val all = vars + mapOf("name" to name, "app" to Lines.friendlyApp(s.app))
            line = Lines.fill(bag("m:$base:$personality").next(lines, avoid = shown), all, brain.pools, random)
            shown = line
        }
        return Frame(mood, base, line, null)
    }
}
