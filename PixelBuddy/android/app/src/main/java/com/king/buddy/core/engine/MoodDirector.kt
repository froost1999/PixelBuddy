package com.king.buddy.core.engine

import com.king.buddy.core.brain.Brain
import com.king.buddy.core.brain.MoodDef
import com.king.buddy.core.brain.RuleEngine
import com.king.buddy.core.brain.Signals
import com.king.buddy.core.protocol.Incoming
import kotlin.random.Random

data class Frame(val mood: MoodDef, val baseMoodId: String, val line: String, val reaction: String?)

private data class ActiveReaction(val trigger: String, val mood: String, val line: String, val untilMs: Long)

object Lines {
    // Both braces escaped: Android's regex engine (ICU) rejects a bare "}", unlike desktop Java.
    private val VAR = Regex("\\{(\\w+)\\}")
    private val FRIENDLY = mapOf(
        "code" to "VS Code", "studio64" to "Android Studio", "idea64" to "IntelliJ", "chrome" to "Chrome",
        "msedge" to "Edge", "firefox" to "Firefox", "winword" to "Word", "excel" to "Excel",
        "powerpnt" to "PowerPoint", "ms-teams" to "Teams", "teams" to "Teams", "spotify" to "Spotify",
        "windowsterminal" to "Terminal", "explorer" to "Explorer", "obsidian" to "Obsidian", "zoom" to "Zoom",
    )

    fun fill(template: String, vars: Map<String, String>): String =
        VAR.replace(template) { m -> vars[m.groupValues[1]] ?: "" }.trim()

    fun friendlyApp(app: String): String {
        val a = RuleEngine.normalizeApp(app)
        if (a.isEmpty()) return "Desktop"
        return FRIENDLY[a] ?: a.replaceFirstChar { it.uppercase() }
    }
}

object Triggers {
    const val PET = "pet"; const val SHAKE = "shake"; const val NOTIFICATION = "notification"
    const val DOWNLOAD = "download"; const val CALENDAR = "calendar"; const val MISSED_YOU = "missed_you"
    const val LEVEL_UP = "level_up"; const val UNLOCK = "unlock"; const val SMART = "smart"
    const val MORNING = "morning"; const val FED = "fed"; const val PLUGGED = "plugged"
    const val FOCUS_DONE = "focus_done"; const val BREAK_DONE = "break_done"; const val GAME_OVER = "game_over"
    const val ALARM = "alarm"; const val HELLO = "hello"; const val RENAMED = "renamed"
    const val RECAP = "recap"

    /** Every trigger the app can fire. The default rules.json must define each (unit-tested). */
    val ALL = setOf(
        PET, "pet_head", "pet_ears", "pet_belly", "pet_cheek", SHAKE, NOTIFICATION,
        "build_pass", "build_fail", "test_pass", "test_fail", "task_done", "ping", DOWNLOAD,
        "eyes", "water", "posture", CALENDAR, MISSED_YOU, LEVEL_UP, UNLOCK, SMART, MORNING, FED, PLUGGED,
        FOCUS_DONE, BREAK_DONE, GAME_OVER, ALARM, HELLO, RENAMED, RECAP,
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
 * notification…) wins over the rule-based mood. Speech lines rotate every [rotateMs].
 */
class MoodDirector(private val random: Random = Random.Default, private val rotateMs: Long = 9_000) {
    private var reaction: ActiveReaction? = null
    private var lastMood: String? = null
    private var lineAt = 0L
    private var idx = 0

    val reacting: String? get() = reaction?.trigger

    fun react(brain: Brain, trigger: String, vars: Map<String, String>, nowMs: Long): Boolean {
        val r = brain.reactions[trigger] ?: return false
        val template = r.lines[random.nextInt(r.lines.size)]
        reaction = ActiveReaction(trigger, r.mood, Lines.fill(template, vars), nowMs + (r.seconds * 1000).toLong())
        return true
    }

    fun clearReaction() {
        reaction = null
    }

    fun frame(brain: Brain, s: Signals, name: String, personality: String, nowMs: Long): Frame {
        val base = RuleEngine.evaluate(brain, s)
        val r = reaction
        if (r != null) {
            if (nowMs < r.untilMs) return Frame(brain.mood(r.mood), base, r.line, r.trigger)
            reaction = null
        }
        val mood = brain.mood(base)
        val lines = mood.linesFor(personality)
        if (base != lastMood) {
            lastMood = base
            idx = random.nextInt(lines.size)
            lineAt = nowMs
        } else if (nowMs - lineAt >= rotateMs) {
            idx++
            lineAt = nowMs
        }
        val vars = mapOf("name" to name, "app" to Lines.friendlyApp(s.app))
        return Frame(mood, base, Lines.fill(lines[idx % lines.size], vars), null)
    }
}
