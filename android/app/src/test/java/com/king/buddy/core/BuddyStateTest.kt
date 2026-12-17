package com.king.buddy.core

import com.king.buddy.core.needs.Needs
import com.king.buddy.core.needs.NeedsMath
import com.king.buddy.core.needs.TickContext
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.core.settings.Mode
import com.king.buddy.core.skins.Skins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuddyStateTest {
    private val h = NeedsMath.HOUR_MS
    private fun ctx(now: Long, hour: Int = 15, together: Boolean = false, resting: Boolean = false) =
        TickContext(now, hour, 0, together, resting)

    @Test
    fun levelsGrowWithXp() {
        assertEquals(1, NeedsMath.level(0))
        assertEquals(2, NeedsMath.level(20))
        assertEquals(3, NeedsMath.level(80))
        assertEquals(1, NeedsMath.level(-5))
        assertEquals(0.5f, NeedsMath.levelProgress(50), 0.01f)
    }

    @Test
    fun statsDriftByContextAndStayInRange() {
        val start = Needs(energy = 50f, hunger = 50f, happiness = 50f, lastTickMs = 1)
        val awake = NeedsMath.tick(start, ctx(1 + 2 * h))
        assertEquals(42f, awake.energy, 0.01f)
        assertEquals(60f, awake.hunger, 0.01f)
        assertEquals(44f, awake.happiness, 0.01f)
        val asleepTogether = NeedsMath.tick(start, ctx(1 + 2 * h, together = true, resting = true))
        assertEquals(74f, asleepTogether.energy, 0.01f)
        assertEquals(54f, asleepTogether.happiness, 0.01f)
        assertEquals(1 + 2 * h, asleepTogether.lastSeenMs)
        val lunch = NeedsMath.tick(start, ctx(1 + h, hour = 13))
        assertEquals(65f, lunch.hunger, 0.01f)
        val week = NeedsMath.tick(start, ctx(1 + 7 * 24 * h))
        assertEquals(0f, week.energy, 0.01f)   // capped to a day of change, then clamped
        assertEquals(100f, week.hunger, 0.01f)
    }

    @Test
    fun firstTickOnlyStartsTheClock() {
        assertEquals(Needs(lastTickMs = 5), NeedsMath.tick(Needs(), ctx(5)))
        val n = Needs(lastTickMs = 10)
        assertEquals(n, NeedsMath.tick(n, ctx(5))) // clock went backwards: no change
    }

    @Test
    fun interactions() {
        val n = Needs(hunger = 30f, happiness = 98f)
        assertEquals(0f, NeedsMath.feed(n).hunger, 0.01f)
        assertEquals(100f, NeedsMath.feed(n).happiness, 0.01f)
        val p1 = NeedsMath.pet(Needs(), 10_000)
        val p2 = NeedsMath.pet(p1, 10_500) // too soon for more xp
        val p3 = NeedsMath.pet(p2, 12_000)
        assertEquals(listOf(1, 1, 2), listOf(p1.xp, p2.xp, p3.xp))
        assertEquals(20, NeedsMath.focusDone(Needs()).xp)
    }

    @Test
    fun missedYouAfterSixHours() {
        assertFalse(NeedsMath.missedYou(Needs(lastSeenMs = 0), 10 * h))
        assertFalse(NeedsMath.missedYou(Needs(lastSeenMs = h), 6 * h))
        assertTrue(NeedsMath.missedYou(Needs(lastSeenMs = h), 7 * h))
    }

    @Test
    fun needsSurviveSaveAndGarbage() {
        val n = Needs(12f, 34f, 56f, 789, 1_700_000_000_000, 1_700_000_000_001, 5, "2026-12-16")
        assertEquals(n, Needs.fromJson(n.toJson()))
        assertEquals(Needs(), Needs.fromJson("nope"))
        assertEquals(100f, Needs.fromJson("""{"energy":900}""").energy, 0f)
    }

    // ------------------------------------------------------------ skins
    private val pack = Skins.parse(TestFiles.asset("skins.json")).also { assertEquals(emptyList<String>(), it.second) }.first!!

    @Test
    fun seasonalOutfitsOnAuto() {
        assertEquals("santa", Skins.outfitFor(pack, "auto", 1, 12, 16)?.id)
        assertEquals("party", Skins.outfitFor(pack, "auto", 1, 1, 2)?.id)
        assertNull(Skins.outfitFor(pack, "auto", 1, 1, 5))
        assertEquals("witch", Skins.outfitFor(pack, "auto", 1, 10, 31)?.id)
        assertNull(Skins.outfitFor(pack, "santa", 9, 7, 1))   // out of season
        assertNull(Skins.outfitFor(pack, "none", 9, 12, 25))
    }

    @Test
    fun lockedThingsAreNotWorn() {
        assertNull(Skins.outfitFor(pack, "crown", 8, 6, 1))
        assertEquals("crown", Skins.outfitFor(pack, "crown", 9, 6, 1)?.id)
        assertEquals("snow", Skins.speciesFor(pack, "mocha", 4).id)
        assertEquals("mocha", Skins.speciesFor(pack, "mocha", 5).id)
        assertEquals("snow", Skins.speciesFor(pack, "dragon", 99).id)
        assertEquals("snow", Skins.speciesFor(pack, "cat", 99).id) // the old cat from v2.2 becomes the snow bunny
    }

    @Test
    fun levelUpListsUnlocks() {
        assertEquals(listOf("Lop bun", "Little sprout"), Skins.newlyUnlocked(pack, 2, 3))
        assertEquals(emptyList<String>(), Skins.newlyUnlocked(pack, 3, 3))
    }

    @Test
    fun furKeepsItsCoatColourWithAHintOfMood() {
        val snow = pack.species.first { it.id == "snow" }
        val mocha = pack.species.first { it.id == "mocha" }
        val angry = 0xFFE63946L
        val s = Skins.bodyColor(angry, snow)
        listOf((s shr 16) and 0xFF, (s shr 8) and 0xFF, s and 0xFF).forEach { assertTrue("snow stays light", it >= 0xD8) }
        val m = Skins.bodyColor(0xFF7FB3FFL, mocha) // a blue mood doesn't turn the mocha bunny blue
        assertTrue(((m shr 16) and 0xFF) > (m and 0xFF))
        assertEquals(0xFFL, m shr 24)
    }

    @Test
    fun skinFilesMergeAndValidate() {
        val (extra, warnings) = Skins.parse("""{"species":[{"id":"snow","name":"Night bun","ears":"bunny","tail":"puff"},
            {"id":"axo","ears":"gills","tail":"none"}],"outfits":[{"id":"cape","type":"cape"}]}""")
        assertEquals(2, warnings.size)
        val merged = pack.merge(extra!!)
        assertEquals("Night bun", merged.species.first { it.id == "snow" }.name)
        assertEquals("bunny", merged.species.first { it.id == "axo" }.ears) // unknown ears fall back to bunny ears
        assertEquals(pack.outfits.size, merged.outfits.size)
    }

    // ------------------------------------------------------------ settings
    @Test
    fun settingsRoundTripAndForwardCompat() {
        val s = BuddySettings(name = "Biscuit", personality = "sassy", weatherLat = 18.52, weatherLon = 73.85,
            alarmOn = true, activePcId = "pc1")
        assertEquals(s, BuddySettings.fromJson(s.toJson()))
        val fromFuture = BuddySettings.fromJson("""{"name":"Biscuit","hologram":true,"alarmHour":99,"sleepSound":"whale"}""")
        assertEquals("Biscuit", fromFuture.name)
        assertEquals(23, fromFuture.alarmHour)
        assertEquals("rain", fromFuture.sleepSound)
        assertEquals(BuddySettings(), BuddySettings.fromJson("{oops"))
        assertEquals(Mode.HOME, Mode.of("warp"))
        assertEquals(Mode.BEDSIDE, Mode.of("bedside"))
    }
}
