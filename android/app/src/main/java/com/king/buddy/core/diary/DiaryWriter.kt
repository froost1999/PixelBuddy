package com.king.buddy.core.diary

import com.king.buddy.core.diary.DiaryStats.duration

/** The buddy writes the day up in its own words, from the day's numbers. */
object DiaryWriter {
    private val OPENERS = mapOf(
        "cheerful" to "Dear diary ✨",
        "sassy" to "Dear diary, you won't believe this human 💅",
        "shy" to "D-dear diary… 👉👈",
        "sleepy" to "Dear diary… *yawn*",
    )
    private val VERBS = mapOf(
        "coding" to "coding", "browsing" to "browsing", "writing" to "writing", "meeting" to "in meetings",
        "gaming" to "gaming", "music" to "listening to music", "other" to "doing all sorts of things",
    )

    private fun times(n: Int) = when (n) { 1 -> "once"; 2 -> "twice"; else -> "$n times" }

    fun entry(d: DayView, name: String, personality: String, groups: Map<String, List<String>>, today: Boolean): String {
        val a = d.activity
        val b = d.buddy
        val opener = OPENERS[personality] ?: OPENERS.getValue("cheerful")
        val parts = mutableListOf<String>()

        if (a.activeSec >= 60) {
            val cats = DiaryStats.categories(a, groups).filter { it.value > 0 }.toList().sortedByDescending { it.second }
            val (topCat, topSec) = cats.firstOrNull() ?: ("other" to a.activeSec)
            val topApp = DiaryStats.topApps(a, 1).firstOrNull()?.first
            val where = if (topApp != null && topApp != "Other") " in $topApp" else ""
            val span = if (a.first != null && a.last != null && a.last > a.first) {
                " (from ${DiaryStats.clock(a.first)} to ${DiaryStats.clock(a.last)})"
            } else ""
            parts += "${if (today) "Today" else "That day"} we spent ${duration(a.activeSec)} at the PC$span, " +
                "mostly ${VERBS[topCat]}$where (${duration(topSec)})."
        } else {
            parts += if (today) "We haven't been at the PC much today." else "We barely used the PC that day."
        }

        val busy = mutableListOf<String>()
        if (a.keys >= 100) busy += "typed about ${DiaryStats.compact(a.keys)} keys ⌨️"
        if ((b?.focus ?: 0) > 0) busy += "finished ${b!!.focus} focus session${if (b.focus == 1) "" else "s"} 🍅"
        if (busy.isNotEmpty()) parts += "You ${busy.joinToString(" and ")}."

        if (a.songs > 0) {
            val fav = a.artists.firstOrNull()?.first
            parts += "We listened to ${a.songs} song${if (a.songs == 1) "" else "s"}" +
                (if (fav != null && a.artists.first().second >= 2) " (lots of $fav)" else "") + " 🎶."
        }

        val pass = a.hook("build", "pass") + a.hook("test", "pass")
        val fail = a.hook("build", "fail") + a.hook("test", "fail")
        when {
            pass > 0 && fail > 0 -> parts += "Builds passed ${times(pass)} and failed ${times(fail)} 😬, but we got there."
            pass > 0 -> parts += "Builds passed ${times(pass)} ✅."
            fail > 0 -> parts += "Builds failed ${times(fail)}… tomorrow we fix it 💪."
        }

        if (b != null) {
            val care = mutableListOf<String>()
            if (b.pets > 0) care += "petted me ${times(b.pets)} 💕"
            if (b.feeds > 0) care += "fed me ${times(b.feeds)} 🍙"
            if (b.games > 0) care += "played catch-the-hearts with me (best: ${b.bestGame})"
            if (care.isNotEmpty()) parts += "You ${care.joinToString(", ")}."
            if (b.sleepSec >= 3 * 3600) parts += "We slept ${duration(b.sleepSec)} 😴."
        }

        val closer = when {
            b?.myMood != null && b.myMood >= 4 -> "You said it was a good day, and I agree! 🥰"
            b?.myMood != null && b.myMood <= 2 -> "You said it was a tough day. I'm here for you, always 🫂"
            a.activeSec >= 9 * 3600 -> "So much work… please rest, okay? 💤"
            (b?.focus ?: 0) >= 4 -> "So proud of us! 🌟"
            a.activeSec < 1800 && (b?.pets ?: 0) == 0 -> "A cosy, quiet day ☁️"
            else -> "Love, $name 🐾"
        }
        return "$opener ${parts.joinToString(" ")} $closer"
    }
}
