package com.king.buddy.core.diary

import java.time.LocalDate

/** What the phone knows at one tick of the engine. */
data class DiaryTick(
    val hour: Int,
    val minuteOfDay: Int,
    val moodId: String?,          // the rule-based mood (short reactions aren't counted)
    val online: Boolean,
    val pcHasDiary: Boolean,      // the PC keeps its own all-day log: don't duplicate it
    val app: String = "",
    val idle: Int = 0,
    val typingCpm: Int = 0,
    val nowPlaying: String? = null,
    val xp: Int = 0,
    val level: Int = 1,
    val weather: String? = null,
    val tempC: Float? = null,
)

/**
 * Turns engine ticks (every 0.5 s on screen, 30 s otherwise) into whole seconds in
 * today's [BuddyLog]. Pure: the engine owns one and stores what it returns.
 */
class DiaryRecorder {
    private val counter = SecondCounter()
    private var keyCarry = 0f
    private var lastSong: String? = null

    fun tick(log: BuddyLog, t: DiaryTick, dtMs: Long): BuddyLog {
        var l = DiaryMath.xp(log, t.xp, t.level)
        if (t.weather != null && (t.weather != l.weather || t.tempC != l.tempC)) l = l.copy(weather = t.weather, tempC = t.tempC)
        val sec = counter.take(dtMs)
        if (sec <= 0) return l
        if (t.moodId != null) l = DiaryMath.mood(l, t.moodId, sec)
        if (!t.online || t.pcHasDiary) {
            lastSong = null
            return l
        }
        if (t.idle < 60) {
            val seen = DiaryMath.addActive(l.seen, t.app, t.hour, t.minuteOfDay, sec)
            keyCarry += t.typingCpm.coerceAtLeast(0) * sec / 60f
            val k = keyCarry.toInt()
            keyCarry -= k
            l = l.copy(seen = seen.copy(keys = seen.keys + k))
        }
        val np = t.nowPlaying
        l = DiaryMath.addSong(l, np, sec, newPlay = np != null && np != lastSong)
        lastSong = np
        return l
    }
}

/**
 * When to ask the PC for its diary: everything (last [fullDays] days) once per connection,
 * then just yesterday + today every [everyMs] while the app is on screen, or when asked.
 */
class DiarySync(private val fullDays: Int = 120, private val everyMs: Long = 5 * 60_000L) {
    private var connection: Any? = null
    private var lastMs = 0L

    /** [conn] is anything that's new per connection (the PC's hello). Returns (since, limit) or null. */
    fun due(conn: Any?, hasCap: Boolean, visible: Boolean, today: LocalDate, nowMs: Long, force: Boolean = false): Pair<String, Int>? {
        if (conn == null || !hasCap) {
            connection = null
            return null
        }
        if (conn !== connection) {
            connection = conn
            lastMs = nowMs
            return today.minusDays((fullDays - 1).toLong()).toString() to fullDays
        }
        if (force || (visible && nowMs - lastMs >= everyMs)) {
            lastMs = nowMs
            return today.minusDays(1).toString() to 2
        }
        return null
    }
}
