package com.king.buddy.core.settings

import com.king.buddy.core.arr
import com.king.buddy.core.bool
import com.king.buddy.core.habits.Habit
import com.king.buddy.core.habits.HabitPlan
import com.king.buddy.core.habits.HabitsConfig
import com.king.buddy.core.int
import com.king.buddy.core.num
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import com.king.buddy.core.strings
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

enum class Mode(val id: String, val label: String, val emoji: String, val fullScreen: Boolean = false) {
    HOME("home", "Home", "🏠"),
    FOCUS("focus", "Focus", "🎯"),
    MEETING("meeting", "Meeting", "🎧"),
    MACROS("macros", "Macros", "⌨️"),
    SLIDES("slides", "Slides", "🖥️"),
    HUD("hud", "HUD", "🌡️"),
    DESK("desk", "Desk", "🕰️", fullScreen = true),
    BEDSIDE("bedside", "Bedside", "🌙", fullScreen = true);

    companion object {
        fun of(id: String?): Mode = entries.firstOrNull { it.id == id } ?: HOME
    }
}

/** Everything the user can change. Missing keys fall back to defaults, so old saves keep working. */
data class BuddySettings(
    val name: String = "Mochi",
    val named: Boolean = false,      // false until you pick a name (shows the naming card once)
    val babble: Boolean = true,      // Animal-Crossing-style chirpy voice
    val personality: String = "cheerful",
    val species: String = "snow",
    val outfit: String = "auto",
    val eyesFollowCursor: Boolean = true,
    val tiltEyes: Boolean = true,
    val beatSync: Boolean = true,
    val sounds: Boolean = true,
    val haptics: Boolean = true,
    val lightSensor: Boolean = true,
    val shake: Boolean = true,
    val wellnessEyes: Boolean = true,
    val wellnessWater: Boolean = true,
    val wellnessPosture: Boolean = false,
    val calendar: Boolean = false,
    val notifyMirror: Boolean = true,
    val autoDesk: Boolean = true,
    val keepAlive: Boolean = false,
    val smart: Boolean = false,
    val weatherCity: String = "",
    val weatherLat: Double? = null,
    val weatherLon: Double? = null,
    val alarmOn: Boolean = false,
    val alarmHour: Int = 7,
    val alarmMinute: Int = 0,
    val sleepSound: String = "rain",
    val sleepTimerMin: Int = 45,
    val focusWork: Int = 25,
    val focusShort: Int = 5,
    val focusLong: Int = 15,
    val activePcId: String? = null,
    // v2.4: the bunny's room
    val room: Boolean = true,
    val wall: String = "blush",
    val roomHidden: Set<String> = emptySet(),
    // v2.4: focus tags
    val focusTags: List<String> = DEFAULT_TAGS,
    val focusTag: String = DEFAULT_TAGS.first(),
    // v2.4: habit reminders (water, stretch, walk)
    val habits: Boolean = true,
    val habitOn: Map<String, Boolean> = emptyMap(),
    val habitEvery: Map<String, Int> = emptyMap(),
    val habitGoal: Map<String, Int> = emptyMap(),
    val habitFrom: Int = 9,
    val habitTo: Int = 21,
) {
    fun habitsConfig(): HabitsConfig = HabitsConfig(
        plans = Habit.entries.associateWith { h ->
            HabitPlan(
                on = habits && (habitOn[h.id] ?: true),
                everyMin = habitEvery[h.id] ?: h.defaultEvery,
                goal = habitGoal[h.id] ?: h.defaultGoal,
            )
        },
        fromHour = habitFrom,
        toHour = habitTo,
    )

    fun toJson(): String = buildJsonObject {
        put("name", name); put("named", named); put("babble", babble); put("personality", personality); put("species", species); put("outfit", outfit)
        put("eyesFollowCursor", eyesFollowCursor); put("tiltEyes", tiltEyes); put("beatSync", beatSync)
        put("sounds", sounds); put("haptics", haptics); put("lightSensor", lightSensor); put("shake", shake)
        put("wellnessEyes", wellnessEyes); put("wellnessWater", wellnessWater); put("wellnessPosture", wellnessPosture)
        put("calendar", calendar); put("notifyMirror", notifyMirror); put("autoDesk", autoDesk)
        put("keepAlive", keepAlive); put("smart", smart)
        put("weatherCity", weatherCity); put("weatherLat", weatherLat); put("weatherLon", weatherLon)
        put("alarmOn", alarmOn); put("alarmHour", alarmHour); put("alarmMinute", alarmMinute)
        put("sleepSound", sleepSound); put("sleepTimerMin", sleepTimerMin)
        put("focusWork", focusWork); put("focusShort", focusShort); put("focusLong", focusLong)
        put("activePcId", activePcId)
        put("room", room); put("wall", wall)
        putJsonArray("roomHidden") { roomHidden.sorted().forEach { add(it) } }
        putJsonArray("focusTags") { focusTags.forEach { add(it) } }
        put("focusTag", focusTag)
        put("habits", habits)
        Habit.entries.forEach { h ->
            habitOn[h.id]?.let { put("habitOn_${h.id}", it) }
            habitEvery[h.id]?.let { put("habitEvery_${h.id}", it) }
            habitGoal[h.id]?.let { put("habitGoal_${h.id}", it) }
        }
        put("habitFrom", habitFrom); put("habitTo", habitTo)
    }.toString()

    companion object {
        val SLEEP_SOUNDS = listOf("rain", "brown", "pink", "off")
        val DEFAULT_TAGS = listOf("📚 Study", "💻 Work", "📖 Reading", "✍️ Writing")
        const val MAX_TAGS = 12
        const val MAX_TAG_LEN = 24

        /** A tag as typed: trimmed, one line, not too long. Null if nothing is left. */
        fun cleanTag(t: String): String? {
            val one = t.replace(Regex("\\s+"), " ").trim()
            // cut by whole characters, so an emoji is never split in half
            val end = if (one.codePointCount(0, one.length) <= MAX_TAG_LEN) one.length else one.offsetByCodePoints(0, MAX_TAG_LEN)
            return one.substring(0, end).trim().ifBlank { null }
        }

        fun fromJson(text: String?): BuddySettings {
            val d = BuddySettings()
            val o = text?.let(::parseObject) ?: return d
            return BuddySettings(
                name = o.str("name")?.let(Names::clean) ?: d.name,
                named = o.bool("named") ?: d.named,
                babble = o.bool("babble") ?: d.babble,
                personality = o.str("personality") ?: d.personality,
                species = o.str("species") ?: d.species,
                outfit = o.str("outfit") ?: d.outfit,
                eyesFollowCursor = o.bool("eyesFollowCursor") ?: d.eyesFollowCursor,
                tiltEyes = o.bool("tiltEyes") ?: d.tiltEyes,
                beatSync = o.bool("beatSync") ?: d.beatSync,
                sounds = o.bool("sounds") ?: d.sounds,
                haptics = o.bool("haptics") ?: d.haptics,
                lightSensor = o.bool("lightSensor") ?: d.lightSensor,
                shake = o.bool("shake") ?: d.shake,
                wellnessEyes = o.bool("wellnessEyes") ?: d.wellnessEyes,
                wellnessWater = o.bool("wellnessWater") ?: d.wellnessWater,
                wellnessPosture = o.bool("wellnessPosture") ?: d.wellnessPosture,
                calendar = o.bool("calendar") ?: d.calendar,
                notifyMirror = o.bool("notifyMirror") ?: d.notifyMirror,
                autoDesk = o.bool("autoDesk") ?: d.autoDesk,
                keepAlive = o.bool("keepAlive") ?: d.keepAlive,
                smart = o.bool("smart") ?: d.smart,
                weatherCity = o.str("weatherCity") ?: d.weatherCity,
                weatherLat = o.num("weatherLat"),
                weatherLon = o.num("weatherLon"),
                alarmOn = o.bool("alarmOn") ?: d.alarmOn,
                alarmHour = (o.int("alarmHour") ?: d.alarmHour).coerceIn(0, 23),
                alarmMinute = (o.int("alarmMinute") ?: d.alarmMinute).coerceIn(0, 59),
                sleepSound = o.str("sleepSound")?.takeIf { it in SLEEP_SOUNDS } ?: d.sleepSound,
                sleepTimerMin = (o.int("sleepTimerMin") ?: d.sleepTimerMin).coerceIn(0, 240),
                focusWork = (o.int("focusWork") ?: d.focusWork).coerceIn(1, 180),
                focusShort = (o.int("focusShort") ?: d.focusShort).coerceIn(1, 60),
                focusLong = (o.int("focusLong") ?: d.focusLong).coerceIn(1, 90),
                activePcId = o.str("activePcId"),
                room = o.bool("room") ?: d.room,
                wall = o.str("wall") ?: d.wall,
                roomHidden = o.arr("roomHidden")?.strings()?.toSet() ?: d.roomHidden,
                focusTags = o.arr("focusTags")?.strings()?.mapNotNull(::cleanTag)?.distinct()?.take(MAX_TAGS)
                    ?.takeIf { it.isNotEmpty() } ?: d.focusTags,
                focusTag = o.str("focusTag")?.let(::cleanTag) ?: d.focusTag,
                habits = o.bool("habits") ?: d.habits,
                habitOn = Habit.entries.mapNotNull { h -> o.bool("habitOn_${h.id}")?.let { h.id to it } }.toMap(),
                habitEvery = Habit.entries.mapNotNull { h -> o.int("habitEvery_${h.id}")?.coerceIn(15, 600)?.let { h.id to it } }.toMap(),
                habitGoal = Habit.entries.mapNotNull { h -> o.int("habitGoal_${h.id}")?.coerceIn(1, 30)?.let { h.id to it } }.toMap(),
                habitFrom = (o.int("habitFrom") ?: d.habitFrom).coerceIn(0, 23),
                habitTo = (o.int("habitTo") ?: d.habitTo).coerceIn(1, 24),
            )
        }
    }
}
