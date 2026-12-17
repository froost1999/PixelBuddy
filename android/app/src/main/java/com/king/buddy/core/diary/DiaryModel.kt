package com.king.buddy.core.diary

import com.king.buddy.core.arr
import com.king.buddy.core.bool
import com.king.buddy.core.float
import com.king.buddy.core.int
import com.king.buddy.core.obj
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import com.king.buddy.core.strings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * What happened at the PC on one day. Comes from the PC companion's own all-day log
 * (protocol `diary/days`), or, with an older companion, from what the phone saw while
 * connected. App names are lowercase process names ("code", "chrome").
 */
data class Activity(
    val apps: Map<String, Int> = emptyMap(),              // seconds active per app
    val hours: List<Map<String, Int>> = EMPTY_HOURS,      // the same, per hour of the day
    val keys: Int = 0,
    val songs: Int = 0,
    val plays: Int = 0,
    val topSongs: List<Pair<String, Int>> = emptyList(),
    val artists: List<Pair<String, Int>> = emptyList(),
    val musicSec: Int = 0,
    val hooks: Map<String, Map<String, Int>> = emptyMap(), // {"build": {"pass": 4, "fail": 1}}
    val downloads: Int = 0,
    val first: Int? = null,                               // minutes after midnight
    val last: Int? = null,
) {
    val activeSec: Int get() = apps.values.sum()
    fun hook(kind: String, status: String): Int = hooks[kind]?.get(status) ?: 0

    fun toJson(): JsonObject = buildJsonObject {
        putJsonObject("apps") { apps.forEach { (k, v) -> put(k, v) } }
        putJsonArray("hours") { hours.forEach { h -> add(JsonObject(h.mapValues { JsonPrimitive(it.value) })) } }
        put("keys", keys); put("songs", songs); put("plays", plays)
        putJsonArray("top_songs") { topSongs.forEach { (t, n) -> addJsonArray { add(t); add(n) } } }
        putJsonArray("artists") { artists.forEach { (a, n) -> addJsonArray { add(a); add(n) } } }
        put("music_sec", musicSec)
        putJsonObject("hooks") { hooks.forEach { (k, m) -> putJsonObject(k) { m.forEach { (s, n) -> put(s, n) } } } }
        put("downloads", downloads); put("first", first); put("last", last)
    }

    companion object {
        val EMPTY_HOURS: List<Map<String, Int>> = List(24) { emptyMap() }

        private fun intMap(o: JsonObject?): Map<String, Int> =
            o?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.let { k to it.toInt() } }
                ?.filter { it.second > 0 }?.toMap() ?: emptyMap()

        private fun pairs(a: JsonArray?): List<Pair<String, Int>> = a?.mapNotNull { el ->
            val p = el as? JsonArray ?: return@mapNotNull null
            val name = (p.getOrNull(0) as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val n = (p.getOrNull(1) as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: return@mapNotNull null
            name.take(80) to n
        } ?: emptyList()

        fun fromJson(o: JsonObject): Activity {
            val hours = o.arr("hours")?.map { intMap(it as? JsonObject) }?.takeIf { it.size == 24 } ?: EMPTY_HOURS
            return Activity(
                apps = intMap(o.obj("apps")),
                hours = hours,
                keys = (o.int("keys") ?: 0).coerceAtLeast(0),
                songs = (o.int("songs") ?: 0).coerceAtLeast(0),
                plays = (o.int("plays") ?: 0).coerceAtLeast(0),
                topSongs = pairs(o.arr("top_songs")),
                artists = pairs(o.arr("artists")),
                musicSec = (o.int("music_sec") ?: 0).coerceAtLeast(0),
                hooks = o.obj("hooks")?.mapNotNull { (k, v) -> (v as? JsonObject)?.let { k to intMap(it) } }?.toMap() ?: emptyMap(),
                downloads = (o.int("downloads") ?: 0).coerceAtLeast(0),
                first = o.int("first")?.takeIf { it in 0..1439 },
                last = o.int("last")?.takeIf { it in 0..1439 },
            )
        }
    }
}

/** What the phone saw on one day: the buddy's side of the diary, plus your mood and note. */
data class BuddyLog(
    val date: String,
    val moods: Map<String, Int> = emptyMap(),      // seconds the buddy spent in each mood
    val pets: Int = 0,
    val feeds: Int = 0,
    val games: Int = 0,
    val bestGame: Int = 0,
    val focus: Int = 0,
    val focusSec: Int = 0,
    val nudges: Map<String, Int> = emptyMap(),     // eyes / water / posture
    val pings: Map<String, Int> = emptyMap(),      // notification app name -> count
    val shakes: Int = 0,
    val xpStart: Int? = null,
    val xpEnd: Int? = null,
    val level: Int? = null,
    val sleepSec: Int = 0,
    val weather: String? = null,
    val tempC: Float? = null,
    val myMood: Int? = null,                       // 1..5, your own rating of the day
    val note: String = "",
    val seen: Activity = Activity(),               // PC activity seen live (used if the PC has no diary)
    val seenSongs: List<String> = emptyList(),
    val recapped: Boolean = false,                 // the evening "look what we did" line was shown
    val focusTags: Map<String, Int> = emptyMap(),  // focus seconds per tag ("📚 Study")
    val snacks: Map<String, Int> = emptyMap(),     // snack id -> times eaten
    val habits: Map<String, Int> = emptyMap(),     // water / stretch / walk -> times done
    val binkies: Int = 0,                          // happy jumps you saw
    val flops: Int = 0,                            // trust flops you got
) {
    val xpGained: Int get() = if (xpStart != null && xpEnd != null) (xpEnd - xpStart).coerceAtLeast(0) else 0

    fun toJson(): String = buildJsonObject {
        put("v", 1); put("date", date)
        putJsonObject("moods") { moods.forEach { (k, v) -> put(k, v) } }
        put("pets", pets); put("feeds", feeds); put("games", games); put("bestGame", bestGame)
        put("focus", focus); put("focusSec", focusSec)
        putJsonObject("nudges") { nudges.forEach { (k, v) -> put(k, v) } }
        putJsonObject("pings") { pings.forEach { (k, v) -> put(k, v) } }
        put("shakes", shakes); put("xpStart", xpStart); put("xpEnd", xpEnd); put("level", level)
        put("sleepSec", sleepSec); put("weather", weather); put("tempC", tempC)
        put("myMood", myMood); put("note", note)
        put("seen", seen.toJson())
        putJsonArray("seenSongs") { seenSongs.forEach { add(it) } }
        put("recapped", recapped)
        putJsonObject("focusTags") { focusTags.forEach { (k, v) -> put(k, v) } }
        putJsonObject("snacks") { snacks.forEach { (k, v) -> put(k, v) } }
        putJsonObject("habits") { habits.forEach { (k, v) -> put(k, v) } }
        put("binkies", binkies); put("flops", flops)
    }.toString()

    companion object {
        private fun ints(o: JsonObject?): Map<String, Int> =
            o?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.toIntOrNull()?.let { k to it } }?.toMap() ?: emptyMap()

        fun fromJson(text: String): BuddyLog? {
            val o = parseObject(text) ?: return null
            val date = o.str("date") ?: return null
            return BuddyLog(
                date = date,
                moods = ints(o.obj("moods")),
                pets = o.int("pets") ?: 0, feeds = o.int("feeds") ?: 0,
                games = o.int("games") ?: 0, bestGame = o.int("bestGame") ?: 0,
                focus = o.int("focus") ?: 0, focusSec = o.int("focusSec") ?: 0,
                nudges = ints(o.obj("nudges")), pings = ints(o.obj("pings")),
                shakes = o.int("shakes") ?: 0,
                xpStart = o.int("xpStart"), xpEnd = o.int("xpEnd"), level = o.int("level"),
                sleepSec = o.int("sleepSec") ?: 0,
                weather = o.str("weather"), tempC = o.float("tempC"),
                myMood = o.int("myMood")?.takeIf { it in 1..5 },
                note = o.str("note").orEmpty(),
                seen = o.obj("seen")?.let { Activity.fromJson(it) } ?: Activity(),
                seenSongs = o.arr("seenSongs")?.strings().orEmpty(),
                recapped = o.bool("recapped") ?: false,
                focusTags = ints(o.obj("focusTags")).filterValues { it > 0 }.mapKeys { it.key.take(40) },
                snacks = ints(o.obj("snacks")).filterValues { it > 0 },
                habits = ints(o.obj("habits")).filterValues { it > 0 },
                binkies = (o.int("binkies") ?: 0).coerceAtLeast(0),
                flops = (o.int("flops") ?: 0).coerceAtLeast(0),
            )
        }
    }
}

/** One day as shown in the diary: the PC's log if we have it, else what the phone saw. */
data class DayView(val date: String, val pc: Activity?, val buddy: BuddyLog?) {
    val activity: Activity get() = pc ?: buddy?.seen ?: Activity()
    val fromPc: Boolean get() = pc != null
    val hasAnything: Boolean get() = activity.activeSec > 0 ||
        (buddy?.let { it.moods.isNotEmpty() || it.pets > 0 || it.myMood != null || it.habits.isNotEmpty() || it.focusSec > 0 } ?: false)
}

/** Reads the `diary/days` payload into (date, activity) pairs. */
fun parseDiaryDays(payload: JsonObject): List<Pair<String, Activity>> =
    payload.arr("days")?.mapNotNull { el: JsonElement ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val date = o.str("date")?.takeIf { DiaryDates.valid(it) } ?: return@mapNotNull null
        date to Activity.fromJson(o)
    } ?: emptyList()
