package com.king.buddy.core.brain

import com.king.buddy.core.strings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Everything a rule can look at, gathered from the PC, the phone and the buddy itself. */
data class Signals(
    val online: Boolean = false,
    val app: String = "",
    val cpu: Float = 0f,
    val idle: Int = 0,
    val nowPlaying: Boolean = false,
    val typingCpm: Int = 0,
    val pcBattery: Int? = null,
    val pcPlugged: Boolean? = null,
    val cpuTemp: Float? = null,
    val gpuTemp: Float? = null,
    val hour: Int = 12,
    val month: Int = 6,
    val day: Int = 15,
    val phoneBattery: Int = 100,
    val phoneCharging: Boolean = false,
    val dark: Boolean = false,
    val faceDown: Boolean = false,
    val energy: Float = 80f,
    val hunger: Float = 20f,
    val happiness: Float = 70f,
    val weather: String? = null,
    val mode: String = "home",
    val distracted: Boolean = false,
)

object RuleEngine {
    val SUPPORTED = setOf(
        "online", "idleAtLeast", "cpuAtLeast", "appAny", "appGroup", "nowPlaying", "typingAtLeast",
        "pcBatteryBelow", "cpuTempAtLeast", "gpuTempAtLeast", "hourIn", "monthIn", "phoneBatteryBelow",
        "phoneCharging", "dark", "faceDown", "energyBelow", "hungerAbove", "happinessBelow", "weatherAny",
        "modeAny", "distracted",
    )

    fun normalizeApp(app: String): String = app.lowercase().trim().removeSuffix(".exe")

    fun appMatches(app: String, keywords: List<String>): Boolean {
        val a = normalizeApp(app)
        return a.isNotEmpty() && keywords.any { it.isNotEmpty() && a.contains(it.lowercase()) }
    }

    fun inGroup(brain: Brain, app: String, group: String): Boolean =
        appMatches(app, brain.groups[group] ?: emptyList())

    /** First matching rule wins; "chill" if nothing matches. */
    fun evaluate(brain: Brain, s: Signals): String =
        brain.rules.firstOrNull { it.mood in brain.moods && matches(it.conditions, s, brain.groups) }?.mood ?: "chill"

    private fun JsonElement.num(): Double? = (this as? JsonPrimitive)?.doubleOrNull
    private fun JsonElement.flag(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull
    private fun JsonElement.text(): String? = (this as? JsonPrimitive)?.contentOrNull
    private fun JsonElement.list(): List<String> = (this as? JsonArray)?.strings().orEmpty()

    /** Every condition must hold. A condition this build doesn't know makes the rule not match. */
    fun matches(cond: JsonObject, s: Signals, groups: Map<String, List<String>>): Boolean {
        for ((key, v) in cond) {
            val ok = when (key) {
                "online" -> v.flag()?.let { it == s.online }
                "idleAtLeast" -> v.num()?.let { s.idle >= it }
                "cpuAtLeast" -> v.num()?.let { s.cpu >= it }
                "appAny" -> appMatches(s.app, v.list())
                "appGroup" -> v.text()?.let { appMatches(s.app, groups[it] ?: emptyList()) }
                "nowPlaying" -> v.flag()?.let { it == s.nowPlaying }
                "typingAtLeast" -> v.num()?.let { s.typingCpm >= it }
                "pcBatteryBelow" -> v.num()?.let { s.pcBattery != null && s.pcBattery < it && s.pcPlugged != true }
                "cpuTempAtLeast" -> v.num()?.let { s.cpuTemp != null && s.cpuTemp >= it }
                "gpuTempAtLeast" -> v.num()?.let { s.gpuTemp != null && s.gpuTemp >= it }
                "hourIn" -> (v as? JsonArray)?.let { arr ->
                    val from = arr.getOrNull(0)?.num()?.toInt() ?: return false
                    val to = arr.getOrNull(1)?.num()?.toInt() ?: return false
                    if (from <= to) s.hour in from until to else s.hour >= from || s.hour < to
                }
                "monthIn" -> (v as? JsonArray)?.mapNotNull { it.num()?.toInt() }?.contains(s.month)
                "phoneBatteryBelow" -> v.num()?.let { s.phoneBattery < it }
                "phoneCharging" -> v.flag()?.let { it == s.phoneCharging }
                "dark" -> v.flag()?.let { it == s.dark }
                "faceDown" -> v.flag()?.let { it == s.faceDown }
                "energyBelow" -> v.num()?.let { s.energy < it }
                "hungerAbove" -> v.num()?.let { s.hunger > it }
                "happinessBelow" -> v.num()?.let { s.happiness < it }
                "weatherAny" -> s.weather != null && s.weather in v.list()
                "modeAny" -> s.mode in v.list()
                "distracted" -> v.flag()?.let { it == s.distracted }
                else -> false
            }
            if (ok != true) return false
        }
        return true
    }
}
