package com.king.buddy.core.diary

import com.king.buddy.core.brain.RuleEngine
import java.time.LocalDate
import java.time.format.DateTimeParseException

object DiaryDates {
    fun valid(s: String): Boolean = try {
        s.length == 10 && LocalDate.parse(s).toString() == s
    } catch (e: DateTimeParseException) {
        false
    }

    /** [days] dates ending at [end], oldest first. */
    fun range(end: LocalDate, days: Int): List<LocalDate> = (days - 1 downTo 0).map { end.minusDays(it.toLong()) }
}

/** Turns time into whole seconds without losing the half-seconds between ticks. */
class SecondCounter {
    private var carryMs = 0L
    fun take(dtMs: Long): Int {
        carryMs += dtMs.coerceIn(0, 120_000)
        val whole = carryMs / 1000
        carryMs -= whole * 1000
        return whole.toInt()
    }
}

/** Small pure updates the phone's recorder makes as the day goes on. */
object DiaryMath {
    private const val MAX_SONGS = 300

    fun bump(m: Map<String, Int>, key: String, by: Int = 1): Map<String, Int> =
        if (by == 0) m else m + (key to ((m[key] ?: 0) + by))

    fun addActive(a: Activity, app: String, hour: Int, minuteOfDay: Int, sec: Int): Activity {
        val name = RuleEngine.normalizeApp(app)
        if (sec <= 0 || name.isEmpty() || hour !in 0..23) return a
        val hours = a.hours.toMutableList().also { it[hour] = bump(it[hour], name, sec) }
        return a.copy(
            apps = bump(a.apps, name, sec), hours = hours,
            first = a.first ?: minuteOfDay, last = minuteOfDay,
        )
    }

    fun addHook(a: Activity, kind: String, status: String): Activity =
        a.copy(hooks = a.hooks + (kind to bump(a.hooks[kind] ?: emptyMap(), status)))

    /**
     * Fallback song counting while the phone watches (only used without a PC diary).
     * [newPlay] = the title just changed; [songs] counts distinct titles, [plays] every start.
     */
    fun addSong(log: BuddyLog, title: String?, musicSec: Int, newPlay: Boolean = true): BuddyLog {
        if (title == null) return log
        val plays = log.seen.plays + if (newPlay) 1 else 0
        val seen = log.seen.copy(musicSec = log.seen.musicSec + musicSec, plays = plays)
        if (title in log.seenSongs || log.seenSongs.size >= MAX_SONGS) return log.copy(seen = seen)
        val songs = log.seenSongs + title
        return log.copy(seenSongs = songs, seen = seen.copy(songs = songs.size))
    }

    /** The evening recap: once a day, after 20:00, on screen, and only after a real day together. */
    fun recapDue(log: BuddyLog, activeSec: Int, hour: Int, visible: Boolean): Boolean =
        visible && hour >= 20 && !log.recapped && activeSec >= 30 * 60

    /** Bedside time counts as sleep if it was at least 20 minutes (and not a forgotten phone: at most 16 h). */
    fun sleepSeconds(startMs: Long, endMs: Long): Int {
        val sec = ((endMs - startMs) / 1000).toInt()
        return if (sec in 20 * 60..16 * 3600) sec else 0
    }

    fun mood(log: BuddyLog, moodId: String, sec: Int): BuddyLog = if (sec <= 0) log else log.copy(moods = bump(log.moods, moodId, sec))

    fun xp(log: BuddyLog, xp: Int, level: Int): BuddyLog = log.copy(xpStart = log.xpStart ?: xp, xpEnd = xp, level = level)
}
