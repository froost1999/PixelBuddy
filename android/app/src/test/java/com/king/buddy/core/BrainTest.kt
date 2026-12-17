package com.king.buddy.core

import com.king.buddy.core.brain.Brain
import com.king.buddy.core.brain.BrainEditor
import com.king.buddy.core.brain.BrainParser
import com.king.buddy.core.brain.RuleEngine
import com.king.buddy.core.brain.Signals
import com.king.buddy.core.engine.MoodDirector
import com.king.buddy.core.engine.Triggers
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BrainTest {
    private val parsed = BrainParser.parse(TestFiles.asset("rules.json"))
    private val brain: Brain = parsed.brain!!
    private val online = Signals(online = true, app = "explorer.exe", hour = 14)

    @Test
    fun defaultRulesParseWithoutErrorsOrWarnings() {
        assertEquals(emptyList<String>(), parsed.errors)
        assertEquals(emptyList<String>(), parsed.warnings) // every look/fx/condition is one this app knows
        assertTrue(brain.moods.size >= 30)
    }

    @Test
    fun everyTriggerTheAppFiresHasAReaction() {
        assertEquals(emptySet<String>(), Triggers.ALL - brain.reactions.keys)
    }

    @Test
    fun everyGroupUsedByARuleExists() {
        val used = brain.rules.mapNotNull { (it.conditions["appGroup"] as? kotlinx.serialization.json.JsonPrimitive)?.content }
        assertEquals(emptySet<String>(), used.toSet() - brain.groups.keys)
        assertTrue("distractions" in brain.groups)
    }

    private fun mood(s: Signals) = RuleEngine.evaluate(brain, s)

    @Test
    fun scenarios() {
        val cases = listOf(
            online.copy(app = "Code.exe") to "coding",
            online.copy(app = "studio64.exe") to "coding",
            online.copy(app = "notepad++.exe") to "coding",       // not "writing", coding wins
            online.copy(app = "notepad.exe") to "writing",
            online.copy(app = "chrome.exe") to "browsing",
            online.copy(app = "chrome.exe", nowPlaying = true) to "music",
            online.copy(app = "explorer.exe", nowPlaying = true) to "music",
            online.copy(app = "ms-teams.exe") to "meeting",
            online.copy(app = "valorant.exe") to "gaming",
            online.copy(app = "code.exe", typingCpm = 420) to "excited",
            online.copy(app = "code.exe", cpu = 95f) to "busy",
            online.copy(app = "code.exe", cpuTemp = 93f) to "hot",
            online.copy(app = "code.exe", idle = 600) to "sleepy",
            online.copy(pcBattery = 9, pcPlugged = false) to "pc_low_battery",
            online.copy(pcBattery = 9, pcPlugged = true) to "chill",
            Signals(online = false) to "lonely",
            online.copy(phoneBattery = 8) to "phone_low_battery",
            online.copy(phoneBattery = 8, phoneCharging = true) to "chill",
            online.copy(energy = 5f) to "tired",
            online.copy(hunger = 95f) to "hungry",
            online.copy(dark = true, app = "code.exe") to "sleepy",
            online.copy(faceDown = true, mode = "focus") to "hiding",
            online.copy(mode = "focus", app = "code.exe") to "focus",
            online.copy(mode = "focus", distracted = true) to "side_eye",
            online.copy(mode = "meeting") to "masked",
            online.copy(mode = "bedside") to "sleepy",
            online.copy(weather = "rain") to "rainy",
            online.copy(hour = 2) to "night",
            online.copy(hour = 23) to "night",
            online.copy(hour = 5) to "chill",
            online to "chill",
        )
        for ((s, expected) in cases) assertEquals(s.toString(), expected, mood(s))
    }

    private fun custom(rules: String): Brain =
        BrainParser.parse("""{"moods":{"chill":{"color":"#FFFFFF"},"x":{"color":"#000000"}},"rules":$rules}""").brain!!

    @Test
    fun unknownConditionsMakeARuleNotMatchSoNewerFilesDontBreakOldBuilds() {
        val p = BrainParser.parse("""{"moods":{"chill":{"color":"#FFFFFF"},"x":{"color":"#000000"}},
            "rules":[{"mood":"x","if":{"moonPhaseIs":"full"}},{"mood":"chill","if":{}}]}""")
        assertTrue(p.warnings.single().contains("moonPhaseIs"))
        assertEquals("chill", RuleEngine.evaluate(p.brain!!, Signals()))
    }

    @Test
    fun wrongValueTypesNeverMatch() {
        val b = custom("""[{"mood":"x","if":{"idleAtLeast":"soon"}},{"mood":"x","if":{"online":"yes"}}]""")
        assertEquals("chill", RuleEngine.evaluate(b, Signals(idle = 9999, online = true)))
    }

    @Test
    fun hourRangesWrapMidnight() {
        val b = custom("""[{"mood":"x","if":{"hourIn":[22,6]}}]""")
        assertEquals("x", RuleEngine.evaluate(b, Signals(hour = 22)))
        assertEquals("x", RuleEngine.evaluate(b, Signals(hour = 0)))
        assertEquals("chill", RuleEngine.evaluate(b, Signals(hour = 6)))
        val day = custom("""[{"mood":"x","if":{"hourIn":[9,17]}}]""")
        assertEquals("x", RuleEngine.evaluate(day, Signals(hour = 9)))
        assertEquals("chill", RuleEngine.evaluate(day, Signals(hour = 17)))
    }

    @Test
    fun brokenFilesReportErrorsInsteadOfCrashing() {
        assertNull(BrainParser.parse("{").brain)
        assertTrue(BrainParser.parse("""{"moods":{"x":{}},"rules":[]}""").errors.any { "chill" in it })
        val w = BrainParser.parse("""{"moods":{"chill":{"color":"nope","eyes":"laser"}},
            "rules":[{"mood":"ghost"}],"reactions":{"pet":{"mood":"ghost"}}}""")
        assertNotNull(w.brain)
        assertEquals(4, w.warnings.size)
        assertEquals("normal", w.brain!!.mood("chill").eyes)
    }

    @Test
    fun editorUpdatesAGroupAndKeepsEverythingElse() {
        val edited: JsonObject = BrainEditor.setGroup(brain.raw, "coding", listOf("Code", "vim", "vim"))
        val again = BrainParser.parse(edited).brain!!
        assertEquals(listOf("code", "vim"), again.groups["coding"])
        assertEquals(brain.rules.size, again.rules.size)
        assertEquals(brain.reactions.keys, again.reactions.keys)
        assertEquals("coding", RuleEngine.evaluate(again, online.copy(app = "vim.exe")))
        assertEquals(again.groups, BrainParser.parse(BrainEditor.pretty(edited)).brain!!.groups)
    }

    @Test
    fun personalityLinesAndPlaceholders() {
        val d = MoodDirector(Random(1))
        val sassy = d.frame(brain, online, "Mochi", "sassy", 0)
        // the line comes from the sassy deck (slots like {name} or {love} already filled in)
        assertTrue(sassy.line, brain.mood("chill").linesBy.getValue("sassy").any { templateMatches(it, sassy.line) })
        val cheerful = MoodDirector(Random(2)).frame(brain, online, "Mochi", "cheerful", 0)
        assertFalse(cheerful.line.contains("{"))
    }

    @Test
    fun reactionsOverrideTheMoodThenExpire() {
        val d = MoodDirector(Random(3))
        assertTrue(d.react(brain, "notification", mapOf("app" to "Discord"), nowMs = 1_000))
        val during = d.frame(brain, online.copy(app = "code.exe"), "Mochi", "cheerful", 2_000)
        assertEquals("surprised", during.mood.id)
        assertEquals("coding", during.baseMoodId)
        assertTrue(during.line.contains("Discord"))
        val after = d.frame(brain, online.copy(app = "code.exe"), "Mochi", "cheerful", 5_000)
        assertEquals("coding", after.mood.id)
        assertNull(after.reaction)
        assertFalse(d.react(brain, "no_such_trigger", emptyMap(), 0))
    }

    @Test
    fun linesRotate() {
        val d = MoodDirector(Random(4), rotateMs = 1_000)
        val lines = (0..3).map { d.frame(brain, online, "Mochi", "cheerful", it * 1_000L).line }
        assertTrue(lines.toSet().size > 1)
    }

    /** Every fixed piece of the template appears in the line (the slots in between can be anything). */
    private fun templateMatches(template: String, line: String): Boolean =
        template.split(Regex("\\{\\w+\\}")).map { it.trim() }.filter { it.isNotEmpty() }.all { it in line }
}
