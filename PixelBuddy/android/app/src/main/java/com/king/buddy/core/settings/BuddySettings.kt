package com.king.buddy.core.settings

import com.king.buddy.core.bool
import com.king.buddy.core.int
import com.king.buddy.core.num
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class Mode(val id: String, val label: String, val emoji: String, val fullScreen: Boolean = false) {
    HOME("home", "Home", "🏠"),
    FOCUS("focus", "Focus", "🎯"),
    MEETING("meeting", "Meeting", "🎧"),
    MACROS("macros", "Macros", "⌨️"),
    SLIDES("slides", "Slides", "🖥️"),
    HUD("hud", "HUD", "🌡️"),
    GAME("game", "Play", "💕"),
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
    val species: String = "cat",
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
) {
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
    }.toString()

    companion object {
        val SLEEP_SOUNDS = listOf("rain", "brown", "pink", "off")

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
            )
        }
    }
}
