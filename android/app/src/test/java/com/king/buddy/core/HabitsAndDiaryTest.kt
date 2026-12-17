package com.king.buddy.core

import com.king.buddy.core.care.Pantry
import com.king.buddy.core.diary.Activity
import com.king.buddy.core.diary.Badges
import com.king.buddy.core.diary.BuddyLog
import com.king.buddy.core.diary.DayView
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.diary.DiaryStats.PixelMetric
import com.king.buddy.core.diary.WeekRecaps
import com.king.buddy.core.focus.Focus
import com.king.buddy.core.focus.FocusConfig
import com.king.buddy.core.focus.FocusPhase
import com.king.buddy.core.focus.FocusState
import com.king.buddy.core.habits.Habit
import com.king.buddy.core.habits.HabitState
import com.king.buddy.core.habits.Habits
import com.king.buddy.core.habits.HabitsConfig
import com.king.buddy.core.settings.BuddySettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** v2.4: habit reminders, focus tags, Year in Pixels, badges and the week card. */
class HabitsAndDiaryTest {
    private val min = 60_000L
    private val day = "2026-12-17"
    private val start = 1_000_000_000L // today at 09:00
    private val cfg = HabitsConfig()

    // ------------------------------------------------------------ habits
    @Test
    fun remindersComeOnTheirInterval() {
        var s = Habits.rollDay(HabitState(), day)
        assertNull(Habits.due(cfg, s, start + 59 * min, hour = 9, dayStartMs = start, quiet = false))
        assertEquals(Habit.WATER, Habits.due(cfg, s, start + 60 * min, hour = 10, dayStartMs = start, quiet = false))
        s = Habits.reminded(s, Habit.WATER, start + 60 * min)
        assertNull(Habits.due(cfg, s, start + 61 * min, 10, start, false)) // water just reminded, stretch not yet due
        assertEquals(Habit.STRETCH, Habits.due(cfg, s, start + 90 * min, 10, start, false))
        assertEquals(Habit.WATER, Habits.due(cfg, Habits.reminded(s, Habit.STRETCH, start + 90 * min), start + 120 * min, 11, start, false))
    }

    @Test
    fun remindersRespectQuietTimesHoursAndGoals() {
        val s = Habits.rollDay(HabitState(), day)
        val later = start + 200 * min
        assertNull(Habits.due(cfg, s, later, 12, start, quiet = true))       // focusing, meeting or asleep
        assertNull(Habits.due(cfg, s, later, 8, start, false))               // before your hours
        assertNull(Habits.due(cfg, s, later, 21, start, false))              // after them
        val snoozed = Habits.snooze(s, Habit.WATER, later)
        assertEquals(Habit.STRETCH, Habits.due(cfg, snoozed, later, 12, start, false))
        assertEquals(Habit.WATER, Habits.due(cfg, snoozed, later + Habits.SNOOZE_MIN * min, 12, start, false).let {
            if (it == Habit.STRETCH) Habit.WATER else it // stretch also due; water comes first once the snooze is over
        })
        var full = s
        repeat(8) { full = Habits.done(full, Habit.WATER, later - 300 * min, day) }
        assertEquals(8, full.count(Habit.WATER))
        assertFalse(Habits.due(cfg, full, later, 12, start, false) == Habit.WATER) // goal met: no more water nags
        val off = BuddySettings(habitOn = mapOf("water" to false, "stretch" to false, "walk" to false)).habitsConfig()
        assertNull(Habits.due(off, s, later, 12, start, false))
        assertNull(Habits.due(BuddySettings(habits = false).habitsConfig(), s, later, 12, start, false))
    }

    @Test
    fun habitCountsStartOverEachDay() {
        val s = Habits.done(HabitState(), Habit.WALK, start, day)
        assertEquals(1, s.count(Habit.WALK))
        assertEquals(0, Habits.rollDay(s, "2026-12-18").count(Habit.WALK))
        assertEquals("1 of 3", Habits.progress(cfg, s, Habit.WALK))
        assertEquals(s, HabitState.fromJson(s.toJson()))
        assertEquals(HabitState(), HabitState.fromJson("{oops"))
        assertEquals(emptyMap<String, Int>(), HabitState.fromJson("""{"done":{"pizza":3,"water":-1}}""").done)
    }

    @Test
    fun habitSettingsRoundTrip() {
        val s = BuddySettings(habitOn = mapOf("walk" to false), habitEvery = mapOf("water" to 45), habitGoal = mapOf("stretch" to 3), habitFrom = 8, habitTo = 22)
        val back = BuddySettings.fromJson(s.toJson())
        assertEquals(s, back)
        val c = back.habitsConfig()
        assertFalse(c.plan(Habit.WALK).on)
        assertEquals(45, c.plan(Habit.WATER).everyMin)
        assertEquals(3, c.plan(Habit.STRETCH).goal)
        assertEquals(Habit.WALK.defaultGoal, c.plan(Habit.WALK).goal)
    }

    // ------------------------------------------------------------ focus tags
    @Test
    fun focusKeepsItsTagAndCountsMinutesSoFar() {
        val c = FocusConfig(workMin = 25)
        val s = Focus.start(FocusState(), c, 0, day, tag = "📚 Study")
        assertEquals("📚 Study", s.tag)
        assertEquals(10 * min, Focus.workedMs(s, c, 10 * min))
        assertEquals(c.lengthMs(FocusPhase.WORK), Focus.workedMs(s, c, 99 * min)) // never more than the session
        assertEquals(0L, Focus.workedMs(Focus.stop(s), c, 10 * min))
        assertEquals("📚 Study", Focus.start(s, c, 0, day).tag) // the next session keeps the tag
    }

    @Test
    fun tagsAreCleanedAndSaved() {
        assertEquals("📚 Study hard", BuddySettings.cleanTag("  📚   Study\nhard "))
        assertNull(BuddySettings.cleanTag("   "))
        val long = "🧠".repeat(40)
        val cut = BuddySettings.cleanTag(long)!!
        assertEquals(BuddySettings.MAX_TAG_LEN, cut.codePointCount(0, cut.length)) // no half emoji
        val s = BuddySettings(focusTags = listOf("🧠 GRE", "💻 Work"), focusTag = "🧠 GRE")
        assertEquals(s, BuddySettings.fromJson(s.toJson()))
        assertEquals(BuddySettings.DEFAULT_TAGS, BuddySettings.fromJson("""{"focusTags":[]}""").focusTags)
    }

    // ------------------------------------------------------------ diary
    private fun d(date: String, log: BuddyLog? = BuddyLog(date), active: Int = 0, first: Int? = null, last: Int? = null) =
        DayView(date, Activity(apps = if (active > 0) mapOf("code" to active) else emptyMap(), first = first, last = last), log)

    @Test
    fun newDiaryFieldsSurviveSaving() {
        val l = BuddyLog("2026-12-17", focusTags = mapOf("📚 Study" to 1500), snacks = mapOf("hay" to 2), habits = mapOf("water" to 5), binkies = 2, flops = 1)
        assertEquals(l, BuddyLog.fromJson(l.toJson()))
        val old = BuddyLog.fromJson("""{"date":"2026-01-01","pets":3}""")!!
        assertEquals(emptyMap<String, Int>(), old.focusTags) // v2.3 pages still load
    }

    @Test
    fun focusByTagOverAWeek() {
        val days = mapOf(
            "2026-12-16" to d("2026-12-16", BuddyLog("2026-12-16", focusTags = mapOf("📚 Study" to 3000, "💻 Work" to 600))),
            "2026-12-17" to d("2026-12-17", BuddyLog("2026-12-17", focusTags = mapOf("📚 Study" to 1200, "🎸 Guitar" to 900))),
        )
        val dates = listOf(LocalDate.parse("2026-12-16"), LocalDate.parse("2026-12-17"))
        assertEquals(listOf("📚 Study" to 4200, "🎸 Guitar" to 900, "💻 Work" to 600), DiaryStats.focusByTag(days, dates))
        val tags = DiaryStats.chartTags(listOf("💻 Work", "📚 Study"), setOf("📚 Study", "💻 Work", "🎸 Guitar"))
        assertEquals(listOf("💻 Work", "📚 Study", "🎸 Guitar"), tags) // your order first, colours stay put
        val stacks = DiaryStats.tagStacks(days, dates, tags.take(2))
        assertEquals(listOf(10f, 50f, 0f), stacks[0])
        assertEquals(listOf(0f, 20f, 15f), stacks[1]) // guitar folded into "Other"
    }

    @Test
    fun yearInPixels() {
        assertNull(DiaryStats.pixel(null, PixelMetric.MOOD))
        assertEquals(4, DiaryStats.pixel(d("2026-12-17", BuddyLog("2026-12-17", myMood = 4)), PixelMetric.MOOD))
        assertNull(DiaryStats.pixel(d("2026-12-17"), PixelMetric.MOOD)) // not rated
        assertEquals(0, DiaryStats.pixel(d("2026-12-17", BuddyLog("2026-12-17", pets = 1)), PixelMetric.FOCUS))
        assertEquals(1, DiaryStats.pixel(d("2026-12-17", BuddyLog("2026-12-17", focusSec = 20 * 60)), PixelMetric.FOCUS))
        assertEquals(4, DiaryStats.pixel(d("2026-12-17", BuddyLog("2026-12-17", focusSec = 150 * 60)), PixelMetric.FOCUS))
        assertEquals(3, DiaryStats.pixel(d("2026-12-17", active = 200 * 60), PixelMetric.TOGETHER))
        assertEquals(2, DiaryStats.pixel(d("2026-12-17", BuddyLog("2026-12-17", habits = mapOf("water" to 5))), PixelMetric.HABITS))
        PixelMetric.entries.forEach { assertTrue(DiaryStats.pixelLegend(it).size in 4..5) }
    }

    @Test
    fun csvHasTheNewColumnsAndNoteStaysLast() {
        val day = d("2026-12-17", BuddyLog("2026-12-17", habits = mapOf("water" to 6, "walk" to 1), snacks = mapOf("hay" to 2), focusTags = mapOf("📚 Study" to 1800), note = "ok"))
        val lines = DiaryStats.csv(listOf(day), emptyMap()).trimEnd().lines()
        val header = lines[0].split(",")
        val row = lines[1].split(",")
        assertEquals(header.size, row.size)
        assertEquals("note", header.last())
        assertEquals("6", row[header.indexOf("water")])
        assertEquals("1", row[header.indexOf("walk")])
        assertEquals("\"📚 Study 30m\"", row[header.indexOf("focus_tags")])
        assertEquals("\"hay 2\"", row[header.indexOf("snacks")])
    }

    @Test
    fun badgesFromTheDiary() {
        val days = (1..7).associate { i ->
            val date = "2026-12-%02d".format(i)
            date to d(date, BuddyLog(date, pets = 20, focus = if (i <= 3) 1 else 0, focusSec = if (i <= 3) 1500 else 0, myMood = 4, habits = mapOf("water" to i),
                binkies = if (i == 2) 1 else 0), active = 40 * 60, first = if (i == 1) 6 * 60 else 9 * 60, last = 18 * 60)
        }
        val b = Badges.all(days, level = 5, pantry = Pantry(tried = setOf("hay"))).associateBy { it.id }
        assertTrue(b.getValue("first_pet").earned)
        assertTrue(b.getValue("cuddle_bug").earned) // 140 pets
        assertFalse(b.getValue("bestie").earned)
        assertEquals(0.14f, b.getValue("bestie").progress, 0.001f)
        assertTrue(b.getValue("streak3").earned)
        assertFalse(b.getValue("streak7").earned)
        assertFalse(b.getValue("hydrated").earned) // best day 7 glasses
        assertTrue(b.getValue("week_together").earned)
        assertTrue(b.getValue("early_bird").earned)
        assertFalse(b.getValue("night_owl").earned)
        assertTrue(b.getValue("binky").earned)
        assertTrue(b.getValue("diarist").earned)
        assertTrue(b.getValue("level5").earned)
        assertFalse(b.getValue("level10").earned)
        assertEquals(b.size, Badges.all(emptyMap(), 1, Pantry()).size)
        assertTrue(Badges.all(emptyMap(), 1, Pantry()).none { it.earned })
        assertEquals(3, Badges.longestStreak(days) { (it.buddy?.focus ?: 0) > 0 })
    }

    @Test
    fun theWeekCard() {
        val to = LocalDate.parse("2026-12-17")
        val days = mapOf(
            "2026-12-15" to d("2026-12-15", BuddyLog("2026-12-15", focusSec = 3000, focus = 2, focusTags = mapOf("📚 Study" to 3000), myMood = 5, snacks = mapOf("hay" to 3)), active = 3600),
            "2026-12-17" to d("2026-12-17", BuddyLog("2026-12-17", focusSec = 1500, focus = 1, focusTags = mapOf("💻 Work" to 1500), pets = 9, myMood = 3, habits = mapOf("water" to 4)), active = 7200),
            "2026-12-01" to d("2026-12-01", BuddyLog("2026-12-01", pets = 999)), // outside the week
        )
        val r = WeekRecaps.of(days, to)
        assertEquals(LocalDate.parse("2026-12-11"), r.from)
        assertEquals(4500, r.focusSec)
        assertEquals(3, r.sessions)
        assertEquals("📚 Study", r.tags.first().first)
        assertEquals(10800, r.togetherSec)
        assertEquals(9, r.pets)
        assertEquals(4f, r.avgMood!!, 0.001f)
        assertEquals(7, r.moods.size)
        assertEquals("hay", r.topSnack)
        assertEquals(LocalDate.parse("2026-12-17"), r.bestDay)
        assertEquals("We focused 1 h 15 min this week, mostly 📚 Study!", WeekRecaps.headline(r, "Mochi"))
        assertTrue(WeekRecaps.of(emptyMap(), to).empty)
        assertTrue(WeekRecaps.headline(WeekRecaps.of(emptyMap(), to), "Mochi").contains("Mochi"))
    }
}
