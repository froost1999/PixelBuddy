package com.king.buddy.core

import com.king.buddy.core.protocol.Incoming
import com.king.buddy.core.protocol.MacroButton
import com.king.buddy.core.protocol.Protocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    private val fixtures = Json.parseToJsonElement(TestFiles.protocol("messages.json").readText()).jsonObject

    private fun pcFixtures() = (fixtures["pc_to_phone"] as JsonArray).map { it.jsonObject }

    @Test
    fun everyPcFixtureDecodesToTheExpectedType() {
        for (f in pcFixtures()) {
            val name = f.str("name")
            val got = Protocol.parse(f["msg"].toString()).joinToString("+") { it::class.simpleName!! }
            assertEquals("fixture $name", f.str("expect"), got)
        }
    }

    @Test
    fun fixtureValuesSurviveDecoding() {
        val byName = pcFixtures().associate { it.str("name")!! to Protocol.parse(it["msg"].toString()) }
        val hello = byName.getValue("hello").single() as Incoming.Hello
        assertEquals(2, hello.version)
        assertTrue("smart" in hello.caps && "macros" in hello.caps)
        assertEquals(listOf("browser", "spotify"), hello.launch)
        assertEquals(Incoming.State("code.exe", 12.5f, 3), byName.getValue("state").single())
        assertEquals(Incoming.NowPlaying(null), byName.getValue("now_playing_stopped").single())
        assertEquals(Incoming.Cursor(-0.25f, 0.5f), byName.getValue("cursor").single())
        assertEquals(Incoming.Battery(14, false), byName.getValue("battery").single())
        assertEquals(Incoming.Temps(71f, 64f, 38f), byName.getValue("temps").single())
        assertEquals(Incoming.Hook("build", "fail", "app"), byName.getValue("build_fail").single())
        assertEquals(
            Incoming.Macros("code", "VS Code", listOf(MacroButton("palette", "Palette"), MacroButton("term", "Terminal"))),
            byName.getValue("macros").single(),
        )
        assertEquals(
            listOf(Incoming.State("code.exe", 12.5f, 3), Incoming.NowPlaying("Artist - Song")),
            byName.getValue("legacy_state"),
        )
    }

    @Test
    fun authMatchesTheFixtureThePcExpects() {
        val expected = (fixtures["phone_to_pc"] as JsonArray).map { it.jsonObject }
            .first { it.str("name") == "auth" }["msg"] as JsonObject
        val ours = Json.parseToJsonElement(Protocol.auth("abcd2345")).jsonObject
        assertEquals(expected, ours)
    }

    @Test
    fun commandsAndSubscriptions() {
        assertEquals("""{"type":"cmd","name":"macro","arg":"palette"}""", Protocol.cmd("macro", "palette"))
        assertEquals("""{"type":"cmd","name":"playpause"}""", Protocol.cmd("playpause"))
        assertEquals("""{"type":"subscribe","topics":["audio","cursor"]}""", Protocol.subscribe(setOf("cursor", "audio")))
    }

    @Test
    fun junkIsIgnoredAndValuesAreClamped() {
        for (bad in listOf("", "nope", "[]", "{\"type\":\"event\"}", "{\"type\":\"bogus\"}")) {
            assertEquals(bad, emptyList<Incoming>(), Protocol.parse(bad))
        }
        val c = Protocol.parse("""{"type":"event","source":"input","kind":"cursor","payload":{"x":9,"y":"-7"}}""")
        assertEquals(listOf(Incoming.Cursor(1f, -1f)), c)
        val badHook = Protocol.parse("""{"type":"event","source":"hook","kind":"build","payload":{"status":"weird"}}""")
        assertEquals(listOf(Incoming.Unknown("hook", "build")), badHook)
        val noPayload = Protocol.parse("""{"type":"event","source":"system","kind":"state"}""")
        assertEquals(listOf(Incoming.State("", 0f, 0)), noPayload)
    }
}
