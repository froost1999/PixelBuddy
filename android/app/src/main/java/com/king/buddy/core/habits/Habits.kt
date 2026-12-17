package com.king.buddy.core.habits

import com.king.buddy.core.int
import com.king.buddy.core.obj
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The small daily habits the bunny reminds you about. */
enum class Habit(val id: String, val emoji: String, val label: String, val defaultEvery: Int, val defaultGoal: Int) {
    WATER("water", "💧", "Water", 60, 8),
    STRETCH("stretch", "🧘", "Stretch", 90, 5),
    WALK("walk", "🚶", "Walk", 120, 3);

    companion object {
        fun of(id: String?): Habit? = entries.firstOrNull { it.id == id }
        val EVERY_CHOICES = listOf(30, 45, 60, 90, 120, 180)
    }
}

data class HabitPlan(val on: Boolean = true, val everyMin: Int, val goal: Int)

/** Reminders only between [fromHour] and [toHour] (24 h clock), e.g. 9 to 21. */
data class HabitsConfig(
    val plans: Map<Habit, HabitPlan> = Habit.entries.associateWith { HabitPlan(true, it.defaultEvery, it.defaultGoal) },
    val fromHour: Int = 9,
    val toHour: Int = 21,
) {
    fun plan(h: Habit): HabitPlan = plans[h] ?: HabitPlan(true, h.defaultEvery, h.defaultGoal)
}

data class HabitState(
    val day: String = "",
    val done: Map<String, Int> = emptyMap(),        // today's count per habit
    val lastMs: Map<String, Long> = emptyMap(),     // last done or reminded, per habit
    val snoozeUntil: Map<String, Long> = emptyMap(),
) {
    fun count(h: Habit) = done[h.id] ?: 0

    fun toJson(): String = buildJsonObject {
        put("day", day)
        putJsonObject("done") { done.forEach { (k, v) -> put(k, v) } }
        putJsonObject("lastMs") { lastMs.forEach { (k, v) -> put(k, v) } }
        putJsonObject("snoozeUntil") { snoozeUntil.forEach { (k, v) -> put(k, v) } }
    }.toString()

    companion object {
        private fun longs(o: JsonObject?): Map<String, Long> = o?.mapNotNull { (k, v) ->
            (v as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong()?.takeIf { it >= 0 && Habit.of(k) != null }?.let { k to it }
        }?.toMap() ?: emptyMap()

        fun fromJson(text: String?): HabitState {
            val o = text?.let(::parseObject) ?: return HabitState()
            return HabitState(
                day = o.str("day") ?: "",
                done = longs(o.obj("done")).mapValues { it.value.toInt().coerceAtMost(999) },
                lastMs = longs(o.obj("lastMs")),
                snoozeUntil = longs(o.obj("snoozeUntil")),
            )
        }
    }
}

/**
 * When to remind you. A habit is due once its interval has passed since you last did it
 * (or were last reminded), inside your active hours, and not while you're focusing, in a
 * meeting or asleep (it waits for you). Done for the day once you hit the goal.
 */
object Habits {
    const val SNOOZE_MIN = 15

    fun rollDay(s: HabitState, day: String): HabitState = if (s.day == day) s else s.copy(day = day, done = emptyMap())

    /** The first habit that's due now, or null. [dayStartMs] is today at [HabitsConfig.fromHour]. */
    fun due(cfg: HabitsConfig, s: HabitState, nowMs: Long, hour: Int, dayStartMs: Long, quiet: Boolean): Habit? {
        if (quiet || hour < cfg.fromHour || hour >= cfg.toHour) return null
        return Habit.entries.firstOrNull { h ->
            val p = cfg.plan(h)
            val since = maxOf(s.lastMs[h.id] ?: 0L, dayStartMs)
            p.on && s.count(h) < p.goal && nowMs >= (s.snoozeUntil[h.id] ?: 0L) && nowMs - since >= p.everyMin * 60_000L
        }
    }

    fun reminded(s: HabitState, h: Habit, nowMs: Long): HabitState = s.copy(lastMs = s.lastMs + (h.id to nowMs))

    fun done(s0: HabitState, h: Habit, nowMs: Long, day: String): HabitState {
        val s = rollDay(s0, day)
        return s.copy(
            done = s.done + (h.id to s.count(h) + 1),
            lastMs = s.lastMs + (h.id to nowMs),
            snoozeUntil = s.snoozeUntil - h.id,
        )
    }

    fun snooze(s: HabitState, h: Habit, nowMs: Long, minutes: Int = SNOOZE_MIN): HabitState =
        s.copy(snoozeUntil = s.snoozeUntil + (h.id to nowMs + minutes * 60_000L))

    /** "3 of 8" etc. for the reminder text. */
    fun progress(cfg: HabitsConfig, s: HabitState, h: Habit): String = "${s.count(h)} of ${cfg.plan(h).goal}"
}
