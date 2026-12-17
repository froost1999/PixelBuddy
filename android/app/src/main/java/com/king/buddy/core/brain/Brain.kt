package com.king.buddy.core.brain

import com.king.buddy.core.BuddyJson
import com.king.buddy.core.arr
import com.king.buddy.core.bool
import com.king.buddy.core.float
import com.king.buddy.core.int
import com.king.buddy.core.obj
import com.king.buddy.core.parseColor
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import com.king.buddy.core.strings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The buddy's "brain" is data (assets/buddy/rules.json, or the user's edited copy):
 * what each mood looks like, which rule picks it, and how it reacts to events.
 * A new mood is a new combination of the drawing parts below, so it needs no rebuild.
 */
object Look {
    val EYES = setOf(
        "normal", "happy", "sleepy", "wide", "closed", "side", "dizzy", "sparkle", "heart", "teary", "squeeze",
        "wink", "dot", "sob", "smug",
    )
    val MOUTHS = setOf("smile", "grin", "open", "flat", "frown", "o", "sleepy", "wavy", "cat", "blep", "pout", "chew", "smirk")
    val BROWS = setOf("none", "determined", "worried", "raised")
    val ACCESSORIES = setOf(
        "none", "glasses", "headset", "controller", "sweat", "tear", "umbrella", "sleepmask", "stars",
        "exclaim", "bowl", "battery", "thermometer",
    )
    val MOTIONS = setOf("breathe", "bounce", "shake", "hide", "stretch", "wiggle", "spin", "tilt", "hop")
    /** Effects and little emotes that float by the head ("question" = ?, "anger" = a cross vein, "dots" = …). */
    val FX = setOf(
        "zzz", "notes", "sparkles", "rain", "steam", "hearts",
        "question", "anger", "dots", "idea", "flowers", "shine", "puff",
    )
    /**
     * Little stubby arms: resting at the sides, waving hi, both up, hiding the eyes, holding
     * something, washing the face, tucked to the chest (standing up), tucked away (loaf), holding an ear.
     */
    val PAWS = setOf("rest", "wave", "cheer", "cover", "hold", "groom", "tuck", "none", "ear")
    /** Context keys for "linesWhen": time of day, day of the week, and the weather. */
    val WHEN = setOf("morning", "afternoon", "evening", "night", "weekend", "monday", "friday", "rain", "snow", "hot", "cold")
    /** Cheeks: soft pink ovals, ovals plus shy "///" lines, or none. */
    val BLUSH = setOf("soft", "lines", "none")
}

data class MoodDef(
    val id: String,
    val color: Long,
    val emoji: String = "😊",
    val eyes: String = "normal",
    val mouth: String = "smile",
    val brows: String = "none",
    val accessory: String = "none",
    val motion: String = "breathe",
    val paws: String = "rest",
    val blush: String = "soft",
    val lookX: Float = 0f,
    val lookY: Float = 0f,
    val scan: Boolean = false,
    val speed: Float = 1f,
    val calm: Boolean = false,
    val beat: Boolean = false,
    val fx: Set<String> = emptySet(),
    val lines: List<String> = listOf("…"),
    val linesBy: Map<String, List<String>> = emptyMap(),
    val linesWhen: Map<String, List<String>> = emptyMap(),
) {
    fun linesFor(personality: String): List<String> = linesBy[personality]?.takeIf { it.isNotEmpty() } ?: lines

    /** The lines to pick from right now: the personality's (or the base) lines, plus any for the moment ([context]). */
    fun linesFor(personality: String, context: Set<String>): List<String> =
        linesFor(personality) + context.sorted().flatMap { linesWhen[it].orEmpty() }

    companion object {
        val FALLBACK = MoodDef("chill", 0xFFFFC8DDL, lines = listOf("Hi hi! 🐾"), calm = true)
    }
}

data class Rule(val mood: String, val conditions: JsonObject)
data class Reaction(
    val trigger: String,
    val mood: String,
    val seconds: Float,
    val lines: List<String>,
    val linesWhen: Map<String, List<String>> = emptyMap(),
) {
    fun linesFor(context: Set<String>): List<String> = lines + context.sorted().flatMap { linesWhen[it].orEmpty() }
}
data class Personality(val id: String, val name: String, val idleEverySec: Int)

data class Brain(
    val moods: Map<String, MoodDef>,
    val groups: Map<String, List<String>>,
    val rules: List<Rule>,
    val reactions: Map<String, Reaction>,
    val notifyApps: Map<String, String>,
    val personalities: Map<String, Personality>,
    val raw: JsonObject,
    /** Word pools a line can borrow from: "{love}" in a line picks one of pools["love"]. */
    val pools: Map<String, List<String>> = emptyMap(),
    /** What the bunny says while it does something on its own ("groom" -> "*washes face*"). */
    val acts: Map<String, List<String>> = emptyMap(),
) {
    fun mood(id: String?): MoodDef = moods[id] ?: moods["chill"] ?: MoodDef.FALLBACK
    fun personality(id: String): Personality =
        personalities[id] ?: personalities["cheerful"] ?: Personality("cheerful", "Cheerful", 35)

    /**
     * Your edited rules, with anything this app version needs but your copy doesn't have
     * (new moods, reactions, pools) filled in from the built-in rules, so new features work
     * even with old custom rules. Your own entries always win.
     */
    fun withMissingFrom(default: Brain): Brain = copy(
        moods = default.moods.filterKeys { it !in moods } + moods,
        reactions = default.reactions.filterKeys { it !in reactions }.filterValues { it.mood in moods || it.mood in default.moods } + reactions,
        pools = default.pools + pools,
        acts = default.acts + acts,
        personalities = if (personalities.isEmpty()) default.personalities else personalities,
    )
}

data class BrainParse(val brain: Brain?, val errors: List<String>, val warnings: List<String>)

object BrainParser {
    fun parse(text: String): BrainParse {
        val root = parseObject(text) ?: return BrainParse(null, listOf("Not valid JSON"), emptyList())
        return parse(root)
    }

    fun parse(root: JsonObject): BrainParse {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val moods = linkedMapOf<String, MoodDef>()
        val moodsObj = root.obj("moods")
        if (moodsObj == null) errors += "Missing \"moods\""
        moodsObj?.forEach { (id, el) ->
            val o = el as? JsonObject ?: run { warnings += "mood $id is not an object"; return@forEach }
            moods[id] = parseMood(id, o, warnings)
        }
        if ("chill" !in moods) errors += "There must be a \"chill\" mood (it's the fallback)"

        val groups = root.obj("groups")?.mapNotNull { (k, v) ->
            (v as? JsonArray)?.strings()?.map { it.lowercase().trim() }?.filter { it.isNotEmpty() }?.let { k to it }
        }?.toMap() ?: emptyMap()

        val rules = mutableListOf<Rule>()
        root.arr("rules")?.forEachIndexed { i, el ->
            val o = el as? JsonObject ?: run { warnings += "rule #${i + 1} is not an object"; return@forEachIndexed }
            val mood = o.str("mood")
            val cond = o.obj("if") ?: JsonObject(emptyMap())
            when {
                mood == null -> warnings += "rule #${i + 1} has no mood, skipped"
                mood !in moods -> warnings += "rule #${i + 1} uses unknown mood '$mood', skipped"
                else -> {
                    cond.keys.filter { it !in RuleEngine.SUPPORTED }.forEach {
                        warnings += "rule #${i + 1}: '$it' isn't supported by this app version, so the rule is skipped"
                    }
                    cond.str("appGroup")?.let { g ->
                        if (g !in groups) warnings += "rule #${i + 1}: group '$g' doesn't exist"
                    }
                    rules += Rule(mood, cond)
                }
            }
        } ?: errors.add("Missing \"rules\"")

        val reactions = linkedMapOf<String, Reaction>()
        root.obj("reactions")?.forEach { (trigger, el) ->
            val o = el as? JsonObject ?: return@forEach
            val mood = o.str("mood")
            if (mood == null || mood !in moods) {
                warnings += "reaction '$trigger' uses unknown mood '$mood', skipped"
                return@forEach
            }
            val lines = o.arr("lines")?.strings().orEmpty().ifEmpty { moods.getValue(mood).lines }
            reactions[trigger] = Reaction(trigger, mood, (o.float("seconds") ?: 3f).coerceIn(0.5f, 60f), lines, linesWhen(o, "reaction $trigger", warnings))
        }
        val pools = stringLists(root.obj("pools"))
        val acts = stringLists(root.obj("acts"))

        val notify = root.obj("notifyApps")?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.content?.let { k to it } }
            ?.toMap() ?: emptyMap()
        val personalities = root.obj("personalities")?.mapNotNull { (k, v) ->
            val o = v as? JsonObject ?: return@mapNotNull null
            k to Personality(k, o.str("name") ?: k, (o.int("idleEverySec") ?: 35).coerceIn(10, 600))
        }?.toMap() ?: emptyMap()

        if (errors.isNotEmpty()) return BrainParse(null, errors, warnings)
        return BrainParse(Brain(moods, groups, rules, reactions, notify, personalities, root, pools, acts), errors, warnings)
    }

    private fun stringLists(o: JsonObject?): Map<String, List<String>> =
        o?.mapNotNull { (k, v) -> (v as? JsonArray)?.strings()?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { k to it } }
            ?.toMap() ?: emptyMap()

    private fun linesWhen(o: JsonObject, what: String, w: MutableList<String>): Map<String, List<String>> {
        val m = stringLists(o.obj("linesWhen"))
        m.keys.filter { it !in Look.WHEN }.forEach { w += "$what: linesWhen '$it' isn't a moment this app knows (${Look.WHEN.joinToString()})" }
        return m.filterKeys { it in Look.WHEN }
    }

    private fun pick(o: JsonObject, key: String, allowed: Set<String>, default: String, id: String, w: MutableList<String>): String {
        val v = o.str(key) ?: return default
        if (v in allowed) return v
        w += "mood $id: $key '$v' isn't a known drawing, using '$default'"
        return default
    }

    private fun parseMood(id: String, o: JsonObject, w: MutableList<String>): MoodDef {
        val look = o.arr("look")?.mapNotNull { (it as? JsonPrimitive)?.content?.toFloatOrNull() }.orEmpty()
        val fx = o.arr("fx")?.strings().orEmpty().filter {
            (it in Look.FX).also { ok -> if (!ok) w += "mood $id: fx '$it' unknown, ignored" }
        }.toSet()
        val color = parseColor(o.str("color")) ?: run { w += "mood $id: bad color, using pink"; 0xFFFFC8DDL }
        val linesBy = o.obj("linesBy")?.mapNotNull { (k, v) -> (v as? JsonArray)?.strings()?.let { k to it } }
            ?.toMap() ?: emptyMap()
        return MoodDef(
            id = id,
            color = color,
            emoji = o.str("emoji") ?: "😊",
            eyes = pick(o, "eyes", Look.EYES, "normal", id, w),
            mouth = pick(o, "mouth", Look.MOUTHS, "smile", id, w),
            brows = pick(o, "brows", Look.BROWS, "none", id, w),
            accessory = pick(o, "accessory", Look.ACCESSORIES, "none", id, w),
            motion = pick(o, "motion", Look.MOTIONS, "breathe", id, w),
            paws = pick(o, "paws", Look.PAWS, "rest", id, w),
            blush = pick(o, "blush", Look.BLUSH, "soft", id, w),
            lookX = look.getOrNull(0)?.coerceIn(-1f, 1f) ?: 0f,
            lookY = look.getOrNull(1)?.coerceIn(-1f, 1f) ?: 0f,
            scan = o.bool("scan") ?: false,
            speed = (o.float("speed") ?: 1f).coerceIn(0.2f, 6f),
            calm = o.bool("calm") ?: false,
            beat = o.bool("beat") ?: false,
            fx = fx,
            lines = o.arr("lines")?.strings()?.ifEmpty { null } ?: listOf("…"),
            linesBy = linesBy,
            linesWhen = linesWhen(o, "mood $id", w),
        )
    }
}

/** Small edits the in-app editor makes, done on the raw JSON so unknown keys survive. */
object BrainEditor {
    fun setGroup(raw: JsonObject, name: String, keywords: List<String>): JsonObject {
        val groups = (raw.obj("groups") ?: JsonObject(emptyMap())).toMutableMap()
        groups[name] = JsonArray(keywords.map { JsonPrimitive(it.lowercase().trim()) }.distinct())
        return JsonObject(raw.toMutableMap().apply { put("groups", JsonObject(groups)) })
    }

    fun pretty(raw: JsonElement): String = BuddyJson.encodeToString(JsonElement.serializer(), raw)
}
