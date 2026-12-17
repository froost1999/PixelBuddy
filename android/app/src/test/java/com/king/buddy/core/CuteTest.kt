package com.king.buddy.core

import com.king.buddy.core.audio.Babble
import com.king.buddy.core.brain.BrainParser
import com.king.buddy.core.brain.Look
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.core.settings.Names
import com.king.buddy.core.skins.Skins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class CuteTest {
    private val brain = BrainParser.parse(TestFiles.asset("rules.json")).brain!!

    // ------------------------------------------------------------ names
    @Test
    fun namesAreCleanedNotRejected() {
        assertEquals("Mochi", Names.clean("  Mochi  "))
        assertEquals("Sir Fluff", Names.clean("Sir\t \n Fluff"))
        assertEquals("Bun\u0000ny".replace("\u0000", ""), Names.clean("Bun\u0000ny"))
        assertEquals(Names.MAX, Names.clean("A".repeat(40))!!.length)
        assertEquals("लड्डू", Names.clean("लड्डू"))
        assertEquals("🐱", Names.clean("🐱"))
        assertNull(Names.clean("   "))
        assertNull(Names.clean("!!!"))
    }

    @Test
    fun dicePicksSomethingNew() {
        repeat(50) { assertTrue(Names.random(Random(it), exclude = "Mochi") != "Mochi") }
        val s = Names.suggestions(Random(1), 8, exclude = "Boba")
        assertEquals(8, s.size)
        assertEquals(8, s.toSet().size)
        assertFalse("Boba" in s)
        Names.SUGGESTIONS.forEach { assertEquals(it, Names.clean(it)) }
    }

    @Test
    fun namingFlagSurvivesSaves() {
        assertFalse(BuddySettings().named) // first launch shows the naming card
        val s = BuddySettings(name = "Boba", named = true, babble = false)
        assertEquals(s, BuddySettings.fromJson(s.toJson()))
        assertEquals(Names.MAX, BuddySettings.fromJson("""{"name":"${"x".repeat(30)}"}""").name.length)
        assertEquals("Mochi", BuddySettings.fromJson("""{"name":"   "}""").name)
    }

    // ------------------------------------------------------------ babble voice
    @Test
    fun syllablesFollowTheLetters() {
        assertEquals(listOf('h', 'i', null, 'h', 'i'), Babble.syllables("Hi hi! 👋"))
        assertEquals(emptyList<Char?>(), Babble.syllables("💕✨ ..."))
        assertEquals(Babble.MAX_SYLLABLES, Babble.syllables("a".repeat(100)).count { it != null })
        assertTrue(Babble.syllables("नमस्ते").isNotEmpty())
    }

    @Test
    fun babbleIsShortQuietAndHasGaps() {
        val rate = 22050
        assertEquals(0, Babble.render("✨", rate).size)
        val pcm = Babble.render("Hi hi!", rate, volume = 0.3f, random = Random(3))
        val seconds = pcm.size / rate.toFloat()
        assertTrue("too long: $seconds", seconds in 0.2f..0.8f)
        assertTrue(pcm.maxOf { abs(it.toInt()) } <= (0.3f * Short.MAX_VALUE).toInt() + 1)
        assertTrue(pcm.maxOf { abs(it.toInt()) } > 2000)
        assertTrue("needs silent gaps between syllables", pcm.count { it.toInt() == 0 } > rate / 50)
        val long = Babble.render("x".repeat(500), rate)
        assertTrue(long.size < rate * 3)
    }

    @Test
    fun voicesFollowPersonalityAndMood() {
        assertTrue(Babble.voiceFor("shy", null).pitch > Babble.voiceFor("sleepy", null).pitch)
        val base = Babble.voiceFor("cheerful", brain.mood("chill")).pitch
        assertTrue(Babble.voiceFor("cheerful", brain.mood("loved")).pitch > base)
        assertTrue(Babble.voiceFor("cheerful", brain.mood("lonely")).pitch < base)
    }

    // ------------------------------------------------------------ looks
    @Test
    fun newLookPartsAreUsedAndKnown() {
        val moods = brain.moods.values
        assertTrue(moods.any { it.eyes == "heart" } && moods.any { it.eyes == "teary" } && moods.any { it.eyes == "squeeze" })
        assertTrue(moods.any { it.mouth == "blep" })
        assertEquals(Look.PAWS, moods.map { it.paws }.toSet()) // every paw pose is used somewhere
        assertTrue(moods.all { it.paws in Look.PAWS && it.blush in Look.BLUSH })
        // "hold" is only for moods that actually hold something
        moods.filter { it.paws == "hold" }.forEach { assertEquals(it.id, "controller", it.accessory) }
    }

    @Test
    fun unknownPawsWarnAndFallBack() {
        val p = BrainParser.parse("""{"moods":{"chill":{"color":"#FFFFFF","paws":"jazz","blush":"glitter"}},"rules":[]}""")
        assertEquals(2, p.warnings.size)
        assertEquals("rest", p.brain!!.mood("chill").paws)
        assertEquals("soft", p.brain!!.mood("chill").blush)
    }

    @Test
    fun everyCoatIsABunnyAndStaysPastel() {
        val pack = Skins.parse(TestFiles.asset("skins.json")).first!!
        assertTrue(pack.species.size >= 3)
        for (sp in pack.species) {
            assertTrue("${sp.id} has bunny ears", sp.ears in setOf("bunny", "lop"))
            assertTrue("${sp.id} has a nose", sp.nose != null)
        }
        assertTrue("a coat is free from the start", pack.species.any { it.unlock <= 1 })
        for (sp in pack.species.filter { it.tint != null }) {
            for (mood in brain.moods.values) {
                val c = Skins.bodyColor(mood.color, sp)
                val channels = listOf((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
                assertTrue("${sp.id}/${mood.id} too dark", channels.max() >= 0xB0)
            }
        }
    }
}
