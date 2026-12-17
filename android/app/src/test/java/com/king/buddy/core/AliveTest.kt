package com.king.buddy.core

import com.king.buddy.core.brain.BrainParser
import com.king.buddy.core.brain.Look
import com.king.buddy.core.care.FeedOutcome
import com.king.buddy.core.care.Feeding
import com.king.buddy.core.care.Pantry
import com.king.buddy.core.care.Snacks
import com.king.buddy.core.engine.LineBag
import com.king.buddy.core.engine.Lines
import com.king.buddy.core.engine.MoodDirector
import com.king.buddy.core.brain.Signals
import com.king.buddy.core.geometry.BuddyGeometry
import com.king.buddy.core.geometry.PetZone
import com.king.buddy.core.home.Room
import com.king.buddy.core.idle.IdleAnim
import com.king.buddy.core.idle.IdleDirector
import com.king.buddy.core.idle.IdleMood
import com.king.buddy.core.idle.TouchBrain
import com.king.buddy.core.idle.Wander
import com.king.buddy.core.needs.Needs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** v2.4: the bunny's body language, touch answers, hopping, snacks, its room and its words. */
class AliveTest {
    private val brain = BrainParser.parse(TestFiles.asset("rules.json")).brain!!

    // ------------------------------------------------------------ idle behaviour
    @Test
    fun idleChoicesFollowHowItFeels() {
        val sleepy = IdleDirector.weights(IdleMood(sleepy = true))
        assertTrue(sleepy.getValue(IdleAnim.LOAF) > sleepy.getValue(IdleAnim.GROOM))
        assertFalse(IdleAnim.PERISCOPE in sleepy)
        assertFalse(IdleAnim.BINKY in sleepy) // no binkies when sleepy
        val happy = IdleDirector.weights(IdleMood(happy = true))
        assertTrue(IdleAnim.BINKY in happy && IdleAnim.ZOOMIES in happy && IdleAnim.FLOP in happy)
        assertFalse(IdleAnim.NUDGE in IdleDirector.weights(IdleMood()))
        assertTrue(IdleAnim.NUDGE in IdleDirector.weights(IdleMood(untouchedMs = 11 * 60_000L)))
        // touch answers are never picked on their own
        listOf(IdleMood(), IdleMood(sleepy = true), IdleMood(happy = true, untouchedMs = 1L shl 40)).forEach { m ->
            assertTrue(IdleDirector.weights(m).keys.none { it.touch })
        }
    }

    @Test
    fun neverTheSameIdleTwiceInARow() {
        val d = IdleDirector(Random(7))
        var now = 0L
        var last: IdleAnim? = null
        repeat(150) {
            now += 200_000
            val p = d.update(now, 0, calm = true, everySec = 10, mood = IdleMood(happy = it % 2 == 0))!!
            assertNotEquals(last, p.anim)
            last = p.anim
            now += p.anim.durationMs + 1
            d.update(now, 0, calm = true, everySec = 10) // finishes it
        }
    }

    // ------------------------------------------------------------ touch
    @Test
    fun petsOnItsFavouriteSpotsEndInAFlop() {
        val b = TouchBrain(Random(1))
        val acts = (0 until 5).map { b.tap(PetZone.HEAD, 1_000L + it * 1_000, happiness = 60f) }
        assertEquals(IdleAnim.BLISS, acts.first())
        assertEquals(IdleAnim.FLOP, acts.last())
        assertEquals(IdleAnim.BLISS, b.tap(PetZone.HEAD, 7_000, 60f)) // counting starts over after a flop
        // spread out over more than 12 s: no flop
        val slow = TouchBrain(Random(1))
        assertTrue((0 until 8).map { slow.tap(PetZone.CHEEK, it * 4_000L, 90f) }.none { it == IdleAnim.FLOP })
        // an unhappy bunny doesn't flop
        val sad = TouchBrain(Random(1))
        assertTrue((0 until 6).map { sad.tap(PetZone.HEAD, it * 500L, 20f) }.none { it == IdleAnim.FLOP })
    }

    @Test
    fun eachSpotHasItsOwnAnswer() {
        val b = TouchBrain(Random(3))
        assertEquals(IdleAnim.EARS_DOWN, b.tap(PetZone.EARS, 0, 50f))
        assertEquals(IdleAnim.CHIN, b.tap(PetZone.CHEEK, 0, 50f))
        assertTrue(b.tap(PetZone.NOSE, 0, 50f) in setOf(IdleAnim.SNEEZE, IdleAnim.SNIFF))
        assertTrue(b.tap(PetZone.TAIL, 0, 50f) in setOf(IdleAnim.TAIL_FLICK, IdleAnim.STARTLE))
        // most rabbits dislike belly rubs: always a thump unless it adores you
        repeat(30) { assertEquals(IdleAnim.THUMP, b.tap(PetZone.BELLY, 0, 50f)) }
        assertTrue((0 until 60).map { b.tap(PetZone.BELLY, 0, 95f) }.toSet() == setOf(IdleAnim.THUMP, IdleAnim.WIGGLE))
        assertEquals("flop", TouchBrain.trigger(PetZone.HEAD, IdleAnim.FLOP))
        assertEquals("pet_nose", TouchBrain.trigger(PetZone.NOSE, IdleAnim.SNEEZE))
    }

    @Test
    fun longStrokesMeltItIntoAFlop() {
        val b = TouchBrain()
        val acts = (0 until 50).map { b.stroke(100) } // 5 s of stroking in 100 ms slices
        assertEquals(IdleAnim.BLISS, acts.first())
        assertEquals(IdleAnim.FLOP, acts[39]) // at 4 s
        val paused = TouchBrain()
        repeat(30) { paused.stroke(100) }
        paused.strokeEnded() // a pause keeps some of the relaxation
        assertEquals(IdleAnim.FLOP, (0 until 25).map { paused.stroke(100) }.last())
    }

    @Test
    fun noseAndTailCanBeTouched() {
        val g = BuddyGeometry.layout(1000f, 1000f)
        assertEquals(PetZone.NOSE, BuddyGeometry.zoneAt(g, g.cx, g.noseY))
        val (tx, ty) = g.tail
        assertEquals(PetZone.TAIL, BuddyGeometry.zoneAt(g, tx + g.bw * 0.05f, ty))
        val moved = g.shifted(120f)
        assertEquals(PetZone.NOSE, BuddyGeometry.zoneAt(moved, g.cx + 120f, g.noseY))
        assertEquals(PetZone.HEAD, BuddyGeometry.zoneAt(g, g.cx, g.top + g.bh * 0.2f))
    }

    @Test
    fun wanderingStaysInTheRoomAndReallyMoves() {
        val r = Random(5)
        var x = 0f
        repeat(500) {
            val next = Wander.next(x, r)
            assertTrue(next in -1f..1f)
            assertTrue(kotlin.math.abs(next - x) >= 0.35f)
            assertTrue(Wander.hops(next - x) in 1..4)
            x = next
        }
    }

    // ------------------------------------------------------------ snacks
    private val hungry = Needs(hunger = 70f, happiness = 50f, xp = 2000) // level 11: everything unlocked

    @Test
    fun itRevealsItsFavouriteAfterAFewFeeds() {
        var p = Feeding.withTastes(Pantry(), Random(2))
        val fav = Snacks.byId(p.favourite)!!
        assertNotEquals(p.favourite, p.meh)
        assertNotEquals("hay", p.favourite)
        var n = hungry
        val outcomes = (1..Snacks.FAV_TO_REVEAL).map {
            val r = Feeding.feed(n.copy(hunger = 70f), p, fav, "2026-12-17")
            p = r.pantry.copy(treatsToday = 0); n = r.needs
            r.outcome
        }
        assertEquals(FeedOutcome.FAVOURITE, outcomes.first())
        assertEquals(FeedOutcome.FOUND_FAVOURITE, outcomes.last())
        assertTrue(p.favouriteKnown)
        assertEquals(FeedOutcome.FAVOURITE, Feeding.feed(n.copy(hunger = 70f), p, fav, "2026-12-17").outcome) // only revealed once
    }

    @Test
    fun treatsAreForSometimes() {
        val p0 = Pantry(favourite = "dandelion", meh = "banana")
        val carrot = Snacks.byId("carrot")!!
        var p = p0
        repeat(Snacks.TREATS_PER_DAY) {
            val r = Feeding.feed(hungry, p, carrot, "2026-12-17")
            assertTrue(r.ate)
            p = r.pantry
        }
        assertEquals(FeedOutcome.TOO_MANY_TREATS, Feeding.feed(hungry, p, carrot, "2026-12-17").outcome)
        assertTrue(Feeding.feed(hungry, p, Snacks.byId("hay")!!, "2026-12-17").ate) // hay is always fine
        assertTrue(Feeding.feed(hungry, p, carrot, "2026-12-18").ate)            // a new day
        assertEquals(FeedOutcome.FULL, Feeding.feed(hungry.copy(hunger = 3f), p0, carrot, "2026-12-17").outcome)
        assertEquals(FeedOutcome.LOCKED, Feeding.feed(Needs(hunger = 70f), p0, Snacks.byId("dandelion")!!, "2026-12-17").outcome)
        val meh = Feeding.feed(hungry, p0, Snacks.byId("banana")!!, "2026-12-17")
        val yum = Feeding.feed(hungry, p0, Snacks.byId("apple")!!, "2026-12-17")
        assertEquals(FeedOutcome.MEH, meh.outcome)
        assertTrue(meh.needs.happiness < yum.needs.happiness)
        assertTrue(yum.needs.hunger < hungry.hunger)
    }

    @Test
    fun pantrySurvivesSavesAndGarbage() {
        val p = Pantry("apple", "banana", true, 4, setOf("apple", "hay"), "2026-12-17", 2, mapOf("apple" to 5))
        assertEquals(p, Pantry.fromJson(p.toJson()))
        assertEquals(Pantry(), Pantry.fromJson("not json"))
        assertEquals(null, Pantry.fromJson("""{"favourite":"pizza","tried":["pizza","hay"]}""").favourite)
        assertEquals(setOf("hay"), Pantry.fromJson("""{"tried":["pizza","hay"]}""").tried)
    }

    @Test
    fun snacksAndRoomUnlockInOrder() {
        assertEquals(Snacks.ALL.map { it.id }.toSet().size, Snacks.ALL.size)
        assertTrue(Snacks.available(1).map { it.id }.containsAll(listOf("hay", "lettuce", "carrot", "strawberry")))
        assertEquals(listOf("🍎 Apple slice"), Snacks.newlyUnlocked(2, 3))
        assertTrue(Snacks.ALL.any { !it.treat } && Snacks.ALL.any { it.treat })
        assertEquals(Room.ITEMS.sortedBy { it.unlock }, Room.ITEMS)
        assertEquals(Room.ITEMS.map { it.id }.toSet().size, Room.ITEMS.size)
        assertEquals(emptySet<String>(), Room.shown(1, emptySet()))
        assertEquals(setOf("rug", "plant"), Room.shown(3, emptySet()))
        assertEquals(setOf("plant"), Room.shown(3, setOf("rug")))
        assertEquals(listOf("🛏️ Bunny bed"), Room.newlyUnlocked(3, 4))
    }

    @Test
    fun theWindowFollowsTheClock() {
        assertEquals(0f, Room.daylight(2, 0))
        assertEquals(1f, Room.daylight(13, 0))
        assertTrue(Room.daylight(6, 30) in 0.1f..0.9f)
        assertTrue(Room.daylight(19, 0) in 0.1f..0.9f)
        assertEquals("night", Room.skyPhase(23, 0))
        assertEquals("dawn", Room.skyPhase(6, 30))
        assertEquals("day", Room.skyPhase(12, 0))
        assertEquals("dusk", Room.skyPhase(18, 0))
        for (h in 0..23) assertTrue(Room.skyArc(h, 30) in 0f..1f)
        assertTrue(Room.skyArc(8, 0) < Room.skyArc(16, 0)) // the sun moves left to right
        assertEquals(Room.wall("blush"), Room.wall("no-such-colour"))
    }

    // ------------------------------------------------------------ words
    @Test
    fun aDeckNeverRepeatsBeforeItsEmpty() {
        val bag = LineBag(Random(9))
        val lines = (1..12).map { "line $it" }
        repeat(5) {
            val round = (1..12).map { bag.next(lines) }
            assertEquals(lines.toSet(), round.toSet())
        }
        var last = ""
        repeat(200) { val l = bag.next(lines); assertNotEquals(last, l); last = l }
        assertEquals("…", bag.next(emptyList()))
    }

    @Test
    fun poolsAndContextFillLines() {
        val pools = mapOf("love" to listOf("💕"), "hey" to listOf("Hiya {name}"))
        assertEquals("Hiya Mochi 💕 Mochi", Lines.fill("{hey} {love} {name}", mapOf("name" to "Mochi"), pools))
        assertEquals("Hi", Lines.fill("Hi {nothing}", emptyMap(), pools))
        assertEquals(setOf("evening", "friday", "rain", "cold"), Lines.context(19, 5, "drizzle", 5f))
        assertEquals(setOf("morning", "weekend", "hot"), Lines.context(9, 7, "clear", 35f))
        assertEquals(setOf("night", "monday", "snow"), Lines.context(2, 1, "snow", null))
        assertEquals("Thursday", Lines.weekday(4))
    }

    @Test
    fun linesChangeWithTheMoment() {
        val chill = brain.mood("chill")
        val morning = chill.linesFor("cheerful", setOf("morning"))
        assertTrue(morning.size > chill.lines.size)
        assertTrue(morning.containsAll(chill.linesWhen.getValue("morning")))
        val d = MoodDirector(Random(11), rotateMs = 1)
        val seen = (0 until 60).map { d.frame(brain, Signals(online = true, app = "explorer.exe", hour = 14), "Mochi", "cheerful", it * 10L, setOf("afternoon")).line }
        assertTrue("only ${seen.toSet().size} different lines", seen.toSet().size >= 30)
    }

    /** Every line only uses slots that its trigger fills in, so nothing ever shows "{snack}" or an empty gap. */
    @Test
    fun everyLineFillsCompletely() {
        val base = setOf("name", "partOfDay", "weekday")
        val moodVars = base + "app"
        val byTrigger = mapOf(
            "notification" to setOf("app"), "download" to setOf("ext"), "calendar" to setOf("minutes"),
            "level_up" to setOf("level"), "unlock" to setOf("item"), "smart" to setOf("text"), "recap" to setOf("time"),
            "fed" to setOf("snack"), "fed_fav" to setOf("snack"), "fav_found" to setOf("snack"), "fed_meh" to setOf("snack"),
            "focus_logged" to setOf("minutes", "tag"), "habit_water" to setOf("count", "goal"),
            "habit_done" to setOf("habit", "count", "goal"), "habit_goal" to setOf("habit", "goal"),
            "build_pass" to setOf("label"), "build_fail" to setOf("label"), "test_pass" to setOf("label"), "test_fail" to setOf("label"), "task_done" to setOf("label"),
        )
        val slot = Regex("\\{(\\w+)\\}")
        fun check(where: String, line: String, allowed: Set<String>) {
            slot.findAll(line).map { it.groupValues[1] }.forEach { v ->
                assertTrue("$where uses {$v} in: $line", v in allowed || v in brain.pools)
            }
            val filled = Lines.fill(line, allowed.associateWith { "X" }, brain.pools)
            assertFalse("$where left a slot: $filled", filled.contains("{") || filled.contains("}"))
            assertTrue("$where is empty", filled.isNotBlank())
        }
        brain.moods.values.forEach { m ->
            (m.lines + m.linesBy.values.flatten() + m.linesWhen.values.flatten()).forEach { check("mood ${m.id}", it, moodVars) }
            m.linesWhen.keys.forEach { assertTrue(it in Look.WHEN) }
        }
        brain.reactions.values.forEach { r ->
            (r.lines + r.linesWhen.values.flatten()).forEach { check("reaction ${r.trigger}", it, base + (byTrigger[r.trigger] ?: emptySet())) }
        }
        brain.acts.forEach { (act, lines) -> lines.forEach { check("act $act", it, base) } }
        brain.pools.values.flatten().forEach { assertFalse("pools can't nest pools: $it", slot.findAll(it).any { m -> m.groupValues[1] in brain.pools }) }
    }

    @Test
    fun plentyToSay() {
        assertTrue(brain.mood("chill").let { it.lines.size + it.linesWhen.values.sumOf { l -> l.size } } >= 70)
        listOf("hello", "pet_head", "fed", "pet_cheek", "missed_you").forEach { t ->
            assertTrue("$t needs more lines", brain.reactions.getValue(t).linesFor(emptySet()).size >= 6)
        }
        // every act the bunny can do on its own has something to say
        IdleAnim.entries.filter { !it.touch }.forEach { a -> assertTrue("no lines for $a", a.name.lowercase() in brain.acts) }
    }

    @Test
    fun oldCustomRulesGetTheNewBits() {
        val old = BrainParser.parse(
            """{"moods":{"chill":{"color":"#FFC8DD","lines":["mine"]}},"rules":[{"mood":"chill","if":{}}],
               "reactions":{"pet":{"mood":"chill","lines":["my pet line"]}}}""",
        ).brain!!
        val merged = old.withMissingFrom(brain)
        assertEquals(listOf("my pet line"), merged.reactions.getValue("pet").lines) // yours wins
        assertEquals(listOf("mine"), merged.mood("chill").lines)
        assertTrue("flop" in merged.reactions && "fed_fav" in merged.reactions)
        assertTrue("content" in merged.moods && "love" in merged.pools && "groom" in merged.acts)
        assertEquals(old.rules, merged.rules)
    }
}
