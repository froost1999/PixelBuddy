package com.king.buddy.core

import com.king.buddy.core.brain.BrainParser
import com.king.buddy.core.diary.Activity
import com.king.buddy.core.diary.BuddyLog
import com.king.buddy.core.diary.DayView
import com.king.buddy.core.diary.DiaryDates
import com.king.buddy.core.diary.DiaryMath
import com.king.buddy.core.diary.DiaryRecorder
import com.king.buddy.core.diary.DiarySync
import com.king.buddy.core.diary.DiaryTick
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.diary.DiaryWriter
import com.king.buddy.core.diary.SecondCounter
import com.king.buddy.core.diary.parseDiaryDays
import com.king.buddy.core.protocol.Incoming
import com.king.buddy.core.protocol.Protocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DiaryTest {
    private val groups = BrainParser.parse(TestFiles.asset("rules.json")).brain!!.groups
    private val fixtureDay: Activity by lazy {
        val f = (Json.parseToJsonElement(TestFiles.protocol("messages.json").readText()).jsonObject["pc_to_phone"] as JsonArray)
            .map { it.jsonObject }.first { it.str("name") == "diary_days" }
        (Protocol.parse(f["msg"].toString()).single() as Incoming.Diary).days.single().second
    }

    // ------------------------------------------------------------ model
    @Test
    fun pcDiaryFixtureDecodes() {
        val a = fixtureDay
        assertEquals(mapOf("code" to 5700, "chrome" to 1500, "ms-teams" to 1800), a.apps)
        assertEquals(24, a.hours.size)
        assertEquals(mapOf("code" to 3300), a.hours[10])
        assertEquals(4, a.hook("build", "pass"))
        assertEquals(0, a.hook("build", "nope"))
        assertEquals(545, a.first)
        assertEquals(9000, a.activeSec)
    }

    @Test
    fun badDaysAreDropped() {
        val payload = Json.parseToJsonElement(
            """{"days":[{"date":"2026-13-40","apps":{}},{"date":"2026-12-16","apps":{"code":"9","x":-5},"hours":[1,2],"first":5000},7]}""",
        ).jsonObject
        val days = parseDiaryDays(payload)
        assertEquals(listOf("2026-12-16"), days.map { it.first })
        assertEquals(mapOf("code" to 9), days.single().second.apps)
        assertEquals(Activity.EMPTY_HOURS, days.single().second.hours)
        assertNull(days.single().second.first)
    }

    @Test
    fun logsRoundTrip() {
        val log = BuddyLog(
            date = "2026-12-16", moods = mapOf("coding" to 300), pets = 3, feeds = 1, games = 2, bestGame = 17,
            focus = 2, focusSec = 3000, nudges = mapOf("eyes" to 4), pings = mapOf("Discord" to 9), shakes = 1,
            xpStart = 10, xpEnd = 55, level = 2, sleepSec = 27000, weather = "rain", tempC = 22.5f, myMood = 4,
            note = "shipped \"v2\"", seen = fixtureDay, seenSongs = listOf("A - B"),
        )
        assertEquals(log, BuddyLog.fromJson(log.toJson()))
        assertEquals(45, log.xpGained)
        assertNull(BuddyLog.fromJson("nope"))
        assertNull(BuddyLog.fromJson("""{"date":"x","myMood":9}""")!!.myMood)
    }

    // ------------------------------------------------------------ recording
    @Test
    fun secondsAddUpAcrossHalfSecondTicks() {
        val c = SecondCounter()
        assertEquals(7, (1..14).sumOf { c.take(500) })
        assertEquals(0, c.take(-5))
    }

    @Test
    fun activeTimeLandsInTheRightAppAndHour() {
        var a = Activity()
        a = DiaryMath.addActive(a, "Code.exe", 9, 9 * 60 + 5, 30)
        a = DiaryMath.addActive(a, "code", 9, 9 * 60 + 6, 30)
        a = DiaryMath.addActive(a, "", 10, 600, 30)
        a = DiaryMath.addActive(a, "chrome", 25, 0, 30)
        assertEquals(mapOf("code" to 60), a.apps)
        assertEquals(mapOf("code" to 60), a.hours[9])
        assertEquals(9 * 60 + 5, a.first)
        assertEquals(9 * 60 + 6, a.last)
        val songs = DiaryMath.addSong(DiaryMath.addSong(BuddyLog("d"), "A - B", 1), "A - B", 1)
        assertEquals(1, songs.seen.songs)
        assertEquals(2, songs.seen.musicSec)
        assertEquals(mapOf("build" to mapOf("fail" to 1)), DiaryMath.addHook(Activity(), "build", "fail").hooks)
    }

    // ------------------------------------------------------------ stats
    @Test
    fun appsAreSortedIntoTheRuleGroups() {
        assertEquals("coding", DiaryStats.category("code", groups))
        assertEquals("coding", DiaryStats.category("notepad++", groups))
        assertEquals("writing", DiaryStats.category("notepad", groups))
        assertEquals("meeting", DiaryStats.category("ms-teams", groups))
        assertEquals("browsing", DiaryStats.category("chrome", groups))
        assertEquals("music", DiaryStats.category("spotify", groups))
        assertEquals("other", DiaryStats.category("explorer", groups))
        val c = DiaryStats.categories(fixtureDay, groups)
        assertEquals(DiaryStats.CATEGORIES, c.keys.toList())
        assertEquals(5700, c["coding"])
        assertEquals(1800, c["meeting"])
        assertEquals(fixtureDay.activeSec, c.values.sum())
    }

    @Test
    fun hourlyAndTopApps() {
        val h = DiaryStats.hourly(fixtureDay)
        assertEquals(3000, h[9])
        assertEquals("VS Code", DiaryStats.topAppOfHour(fixtureDay, 9))
        assertNull(DiaryStats.topAppOfHour(fixtureDay, 3))
        val top = DiaryStats.topApps(fixtureDay, 2)
        assertEquals(listOf("VS Code" to 5700, "Teams" to 1800, "Other" to 1500), top)
    }

    private fun day(date: LocalDate, activeMin: Int, focus: Int = 0, mood: Int? = null) =
        DayView(date.toString(), Activity(apps = mapOf("code" to activeMin * 60)), BuddyLog(date.toString(), focus = focus, myMood = mood))

    @Test
    fun trendsStreaksAndDeltas() {
        val today = LocalDate.of(2026, 12, 17)
        val days = (0 until 10).associate { i ->
            val d = today.minusDays(i.toLong())
            d.toString() to day(d, activeMin = 60 + i * 10, focus = if (i in 1..4) 2 else 0, mood = if (i % 2 == 0) 4 else null)
        }
        val dates = DiaryDates.range(today, 7)
        assertEquals(today.minusDays(6), dates.first())
        assertEquals(today, dates.last())
        val focus = DiaryStats.series(days, dates, DiaryStats::focus)
        assertEquals(listOf(0f, 0f, 2f, 2f, 2f, 2f, 0f), focus)
        assertEquals(4, DiaryStats.streak(days, today) { it.buddy!!.focus > 0 }) // today has none yet: counts from yesterday
        assertEquals(0, DiaryStats.streak(emptyMap(), today) { true })
        val moods = DiaryStats.series(days, dates, DiaryStats::myMood)
        assertEquals(4f, DiaryStats.average(moods)!!, 0.001f)
        assertNull(DiaryStats.average(listOf(null, null)))
        // today 60 min vs previous 7 days averaging 100 min
        assertEquals(-40f, DiaryStats.deltaVsWeek(days, today, DiaryStats::activeMin)!!, 0.001f)
        val stacks = DiaryStats.categoryStacks(days, dates, groups)
        assertEquals(7, stacks.size)
        assertEquals(60 * 60, stacks.last()["coding"])
    }

    @Test
    fun formatting() {
        assertEquals("0 min", DiaryStats.duration(0))
        assertEquals("<1 min", DiaryStats.duration(20))
        assertEquals("45 min", DiaryStats.duration(2700))
        assertEquals("3 h", DiaryStats.duration(10800))
        assertEquals("3 h 12 min", DiaryStats.duration(11520))
        assertEquals(listOf("950", "1.2K", "12K", "1.5M"), listOf(950, 1234, 12400, 1_500_000).map(DiaryStats::compact))
        assertEquals("09:05", DiaryStats.clock(545))
    }

    @Test
    fun csvExport() {
        val d = DayView("2026-12-16", fixtureDay, BuddyLog("2026-12-16", focus = 3, note = "said \"hi\", ok", sleepSec = 27000))
        val lines = DiaryStats.csv(listOf(d), groups).trimEnd().lines()
        assertEquals(2, lines.size)
        val header = lines[0].split(",")
        assertEquals("date", header.first())
        assertEquals("note", header.last())
        assertTrue(lines[1].startsWith("2026-12-16,150,95,25,0,30,0,0,0,12400,14,3,"))
        assertTrue(lines[1].endsWith("\"said \"\"hi\"\", ok\""))
        assertTrue(",7.50," in lines[1])
    }

    // ------------------------------------------------------------ the buddy's entry
    @Test
    fun entryReadsLikeTheDay() {
        val d = DayView("2026-12-16", fixtureDay, BuddyLog("2026-12-16", pets = 23, feeds = 2, focus = 3, myMood = 5))
        val e = DiaryWriter.entry(d, "Boba", "cheerful", groups, today = true)
        assertTrue(e, e.startsWith("Dear diary ✨ Today we spent 2 h 30 min at the PC (from 09:05 to 21:50), mostly coding in VS Code (1 h 35 min)."))
        listOf("12K keys", "3 focus sessions", "14 songs", "lots of Artist", "passed 6 times and failed once",
            "petted me 23 times", "fed me twice", "good day").forEach { assertTrue("missing '$it' in: $e", it in e) }
    }

    @Test
    fun quietDaysAndPersonalities() {
        val quiet = DiaryWriter.entry(DayView("d", null, null), "Mochi", "sleepy", groups, today = false)
        assertTrue(quiet, quiet.startsWith("Dear diary… *yawn* We barely used the PC that day."))
        assertTrue(quiet.endsWith("A cosy, quiet day ☁️"))
        val sad = DiaryWriter.entry(DayView("d", null, BuddyLog("d", myMood = 1)), "Mochi", "shy", groups, today = true)
        assertTrue(sad.startsWith("D-dear diary"))
        assertTrue("here for you" in sad)
        assertFalse(DayView("d", null, null).hasAnything)
        assertTrue(DayView("d", null, BuddyLog("d", seen = fixtureDay)).hasAnything)
        assertFalse(DayView("d", null, BuddyLog("d", seen = fixtureDay)).fromPc)
    }

    // ------------------------------------------------------------ the phone's recorder
    @Test
    fun recorderCountsMoodsAlwaysAndPcOnlyWithoutAPcDiary() {
        val r = DiaryRecorder()
        var log = BuddyLog("d")
        val t = DiaryTick(9, 9 * 60, "happy", online = true, pcHasDiary = false, app = "code", idle = 5,
            typingCpm = 90, nowPlaying = "A - B", xp = 40, level = 2, weather = "rain", tempC = 21f)
        repeat(20) { log = r.tick(log, t, 500) }                       // 10 s on screen
        assertEquals(mapOf("happy" to 10), log.moods)
        assertEquals(mapOf("code" to 10), log.seen.apps)
        assertEquals(15, log.seen.keys)                                // 90 per minute for 10 s
        assertEquals(1, log.seen.songs); assertEquals(1, log.seen.plays); assertEquals(10, log.seen.musicSec)
        assertEquals("rain", log.weather); assertEquals(40, log.xpStart)
        log = r.tick(log, t.copy(nowPlaying = "C - D", xp = 55), 1000)
        assertEquals(2, log.seen.songs); assertEquals(2, log.seen.plays); assertEquals(15, log.xpGained)
        log = r.tick(log, t.copy(nowPlaying = "A - B"), 1000)          // replay: a play, not a new song
        assertEquals(2, log.seen.songs); assertEquals(3, log.seen.plays)

        val away = r.tick(log, t.copy(idle = 300), 10_000)             // away from the keyboard
        assertEquals(log.seen.apps, away.seen.apps)
        val withPcDiary = r.tick(BuddyLog("d"), t.copy(pcHasDiary = true), 10_000)
        assertEquals(Activity(), withPcDiary.seen)                     // the PC's own log wins; no duplicate
        assertEquals(mapOf("happy" to 10), withPcDiary.moods)
    }

    @Test
    fun syncAsksForEverythingOncePerConnectionThenJustRecentDays() {
        val s = DiarySync(fullDays = 120, everyMs = 300_000)
        val today = LocalDate.of(2026, 12, 16)
        val hello1 = Any()
        assertNull(s.due(hello1, hasCap = false, visible = true, today = today, nowMs = 0))
        assertEquals("2026-08-19" to 120, s.due(hello1, true, true, today, 0))
        assertNull(s.due(hello1, true, true, today, 299_000))
        assertNull(s.due(hello1, true, false, today, 400_000))          // not on screen: no polling
        assertEquals("2026-12-15" to 2, s.due(hello1, true, true, today, 400_000))
        assertEquals("2026-12-15" to 2, s.due(hello1, true, false, today, 400_001, force = true))
        assertEquals(120, s.due(Any(), true, true, today, 400_002)!!.second)    // reconnected
        assertNull(s.due(null, true, true, today, 900_000))
    }

    @Test
    fun recapSleepAndRoundTrip() {
        val log = BuddyLog("d")
        assertTrue(DiaryMath.recapDue(log, 45 * 60, 20, visible = true))
        assertFalse(DiaryMath.recapDue(log, 45 * 60, 19, visible = true))
        assertFalse(DiaryMath.recapDue(log, 10 * 60, 21, visible = true))
        assertFalse(DiaryMath.recapDue(log, 45 * 60, 21, visible = false))
        assertFalse(DiaryMath.recapDue(log.copy(recapped = true), 45 * 60, 21, visible = true))
        assertEquals(0, DiaryMath.sleepSeconds(0, 10 * 60_000L))             // a nap on the stand: not sleep
        assertEquals(8 * 3600, DiaryMath.sleepSeconds(0, 8 * 3600_000L))
        assertEquals(0, DiaryMath.sleepSeconds(0, 30 * 3600_000L))           // forgotten on the stand
        val full = BuddyLog("2026-12-16", moods = mapOf("happy" to 5), pets = 3, myMood = 4, note = "Shipped \"v2\" 🎉",
            recapped = true, sleepSec = 27000, seen = fixtureDay, seenSongs = listOf("A - B"))
        assertEquals(full, BuddyLog.fromJson(full.toJson()))
        assertNotNull(BuddyLog.fromJson("{\"date\":\"2026-12-16\",\"myMood\":9}"))
        assertNull(BuddyLog.fromJson("{\"date\":\"2026-12-16\",\"myMood\":9}")!!.myMood)
    }
}
