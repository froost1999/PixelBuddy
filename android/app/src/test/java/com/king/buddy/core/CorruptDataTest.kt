package com.king.buddy.core

import com.king.buddy.core.brain.BrainParser
import com.king.buddy.core.care.Pantry
import com.king.buddy.core.habits.HabitState
import com.king.buddy.core.diary.Activity
import com.king.buddy.core.diary.BuddyLog
import com.king.buddy.core.diary.parseDiaryDays
import com.king.buddy.core.needs.Needs
import com.king.buddy.core.pairing.Pairing
import com.king.buddy.core.protocol.Protocol
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.core.skins.Skins
import com.king.buddy.core.weather.WeatherApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Everything the app reads at start-up (saved settings, needs, PCs, rules, skins, diary pages)
 * or from the network (PC messages, weather) must never throw, however damaged the input.
 * A throw there happens inside Application.onCreate, which means "crashes on open".
 *
 * Each parser gets raw garbage, then a valid document with every field (and every field one
 * level down) swapped in turn for null, a string, negative/huge/fractional numbers, a
 * boolean, an empty list/object, and a list of junk.
 */
class CorruptDataTest {
    private val garbage = listOf(
        "", " ", "{", "}", "[]", "null", "42", "\"text\"", "{\"a\":", "{\"a\":1,}", "\u0000\u0001",
        "{".repeat(200) + "}".repeat(200), "[".repeat(300), "{\"x\":\"\\uZZZZ\"}", "💥",
    )
    private val bad: List<JsonElement> = listOf(
        JsonNull, JsonPrimitive("x"), JsonPrimitive(""), JsonPrimitive(-1), JsonPrimitive(1.5),
        JsonPrimitive(true), JsonPrimitive(Long.MAX_VALUE), JsonPrimitive(1e300), JsonPrimitive(-1e300),
        JsonArray(emptyList()), JsonObject(emptyMap()), JsonArray(listOf(JsonPrimitive("x"), JsonNull)),
    )

    /** The document with one field replaced at a time (top level and one level down). */
    private fun mutations(doc: JsonObject): Sequence<Pair<String, JsonObject>> = sequence {
        for ((k, v) in doc) {
            for (b in bad) yield("$k=$b" to JsonObject(doc + (k to b)))
            val child: JsonObject? = when (v) {
                is JsonObject -> v
                is JsonArray -> v.firstOrNull() as? JsonObject
                else -> null
            }
            if (child != null) for ((ck, _) in child) for (b in bad) {
                val mutated = JsonObject(child + (ck to b))
                val replaced: JsonElement = if (v is JsonArray) JsonArray(listOf(mutated) + v.drop(1)) else mutated
                yield("$k.$ck=$b" to JsonObject(doc + (k to replaced)))
            }
        }
    }

    private val failures = mutableListOf<String>()

    private fun survive(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            val label = what.map { if (it.isISOControl()) '?' else it }.joinToString("")
            if (failures.size < 25) failures += "$label → ${e::class.simpleName}: ${e.message?.take(80)}"
        }
    }

    private fun check(name: String, seed: String, parse: (String) -> Unit) {
        survive("$name(valid seed)") { parse(seed) }
        garbage.forEach { g -> survive("$name(${g.take(12)})") { parse(g) } }
        val doc = Json.parseToJsonElement(seed).jsonObject
        mutations(doc).forEach { (what, m) -> survive("$name[$what]") { parse(m.toString()) } }
    }

    private fun report() = assertTrue("Parsers threw:\n" + failures.joinToString("\n"), failures.isEmpty())

    @Test
    fun savedStateNeverCrashesStartUp() {
        check("BuddySettings", BuddySettings().toJson()) { BuddySettings.fromJson(it) }
        check("Needs", Needs(xp = 120, morningDay = "2026-12-16").toJson()) { Needs.fromJson(it) }
        val pc = Pairing.manual("p1", "Desk", "192.168.1.20", 8765, "abcd1234", tls = true)!!
        check("PCs", "{\"pcs\":" + Pairing.listToJson(listOf(pc, pc.copy(id = "p2"))) + "}") { text ->
            // listFromJson takes the array itself; feed it both the array and the wrapped form
            Pairing.listFromJson(text)
            parseObject(text)?.get("pcs")?.toString()?.let(Pairing::listFromJson)
        }
        check("rules.json", TestFiles.asset("rules.json")) { BrainParser.parse(it) }
        check("skins.json", TestFiles.asset("skins.json")) { Skins.parse(it) }
        val day = parseDiaryDays(diaryPayload()).first().second
        val log = BuddyLog("2026-12-16", moods = mapOf("happy" to 50), pets = 2, myMood = 4, note = "hi", seen = day)
        check("diary page", log.toJson()) { BuddyLog.fromJson(it) }
        check("PC diary day", day.toJson().toString()) { t -> parseObject(t)?.let(Activity::fromJson) }
        // v2.4 files
        val rich = log.copy(focusTags = mapOf("📚 Study" to 1500), snacks = mapOf("hay" to 2), habits = mapOf("water" to 3), binkies = 1, flops = 1)
        check("diary page v2.4", rich.toJson()) { BuddyLog.fromJson(it) }
        check("pantry", Pantry("apple", "banana", true, 3, setOf("hay", "apple"), "2026-12-17", 2, mapOf("apple" to 4)).toJson()) { Pantry.fromJson(it) }
        check("habits", HabitState("2026-12-17", mapOf("water" to 3), mapOf("water" to 5L), mapOf("walk" to 9L)).toJson()) { HabitState.fromJson(it) }
        check("settings v2.4", BuddySettings(focusTags = listOf("🧠 GRE"), habitEvery = mapOf("water" to 45), roomHidden = setOf("rug")).toJson()) {
            BuddySettings.fromJson(it).habitsConfig()
        }
        report()
    }

    @Test
    fun networkInputNeverCrashes() {
        val fixtures = Json.parseToJsonElement(TestFiles.protocol("messages.json").readText()).jsonObject
        (fixtures["pc_to_phone"] as JsonArray).forEach { f ->
            val msg = f.jsonObject["msg"]!!.jsonObject
            check("PC message ${f.jsonObject["name"]}", msg.toString()) { Protocol.parse(it) }
            (msg["payload"] as? JsonObject)?.let { p ->
                mutations(p).forEach { (what, m) ->
                    survive("PC message ${f.jsonObject["name"]} payload[$what]") { Protocol.parse(JsonObject(msg + ("payload" to m)).toString()) }
                }
            }
        }
        check("diary payload", diaryPayload().toString()) { t -> parseObject(t)?.let(::parseDiaryDays) }
        garbage.forEach { g ->
            survive("weather($g)") { WeatherApi.parseForecast(g, 0L) }
            survive("geocode($g)") { WeatherApi.parseGeocode(g) }
        }
        check("forecast", """{"current":{"temperature_2m":21.5,"weather_code":61,"is_day":1}}""") { WeatherApi.parseForecast(it, 0L) }
        check("geocode", """{"results":[{"name":"Pune","latitude":18.5,"longitude":73.8}]}""") { WeatherApi.parseGeocode(it) }
        report()
    }

    private fun diaryPayload(): JsonObject {
        val fixtures = Json.parseToJsonElement(TestFiles.protocol("messages.json").readText()).jsonObject
        val f = (fixtures["pc_to_phone"] as JsonArray).map { it.jsonObject }.first { it["name"].toString().contains("diary") }
        return f["msg"]!!.jsonObject["payload"]!!.jsonObject
    }
}
