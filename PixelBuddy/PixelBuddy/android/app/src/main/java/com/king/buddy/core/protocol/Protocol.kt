package com.king.buddy.core.protocol

import com.king.buddy.core.arr
import com.king.buddy.core.bool
import com.king.buddy.core.float
import com.king.buddy.core.int
import com.king.buddy.core.obj
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import com.king.buddy.core.strings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

data class MacroButton(val id: String, val label: String)

/** Everything the PC can tell the phone. See protocol/PROTOCOL.md. */
sealed interface Incoming {
    data class Hello(val version: Int, val host: String, val caps: Set<String>, val launch: List<String>) : Incoming
    data class State(val app: String, val cpu: Float, val idle: Int) : Incoming
    data class NowPlaying(val title: String?) : Incoming
    data class Typing(val cpm: Int) : Incoming
    data class Cursor(val x: Float, val y: Float) : Incoming
    data class Audio(val level: Float) : Incoming
    data class Mic(val muted: Boolean) : Incoming
    data class Battery(val percent: Int, val plugged: Boolean) : Incoming
    data class Temps(val cpu: Float?, val gpu: Float?, val gpuLoad: Float?) : Incoming
    data class Download(val ext: String) : Incoming
    data class Hook(val kind: String, val status: String, val label: String?) : Incoming
    data class Macros(val app: String, val title: String, val buttons: List<MacroButton>) : Incoming
    data class Smart(val text: String) : Incoming
    /** Daily summaries from the PC's own diary, in reply to [Protocol.diaryRequest]. */
    data class Diary(val days: List<Pair<String, com.king.buddy.core.diary.Activity>>) : Incoming
    /** A newer PC sent something this build doesn't know. Ignored on purpose. */
    data class Unknown(val source: String, val kind: String) : Incoming
}

object Cmd {
    const val PLAYPAUSE = "playpause"; const val NEXT = "next"; const val PREV = "prev"
    const val MUTE = "mute"; const val VOL_UP = "vol_up"; const val VOL_DOWN = "vol_down"
    const val LOCK = "lock"; const val LAUNCH = "launch"
    const val MIC_MUTE = "mic_mute"; const val MEETING_MUTE = "meeting_mute"; const val MEETING_CAMERA = "meeting_camera"
    const val SLIDE_NEXT = "slide_next"; const val SLIDE_PREV = "slide_prev"; const val SLIDE_START = "slide_start"
    const val SLIDE_END = "slide_end"; const val SLIDE_BLACK = "slide_black"
    const val MACRO = "macro"; const val SMART = "smart"; const val PING = "ping"
}

object Topic {
    const val CURSOR = "cursor"; const val AUDIO = "audio"; const val TEMPS = "temps"
}

object Protocol {
    const val VERSION = 2
    val CLIENT_CAPS = listOf("events", Topic.CURSOR, Topic.AUDIO, Topic.TEMPS, "smart")
    private val HOOK_KINDS = setOf("build", "test", "task", "ping")
    private val HOOK_STATUS = setOf("pass", "fail", "done")

    fun parse(text: String): List<Incoming> {
        val m = parseObject(text) ?: return emptyList()
        return when (m.str("type")) {
            "hello" -> listOf(
                Incoming.Hello(
                    version = m.int("v") ?: 1,
                    host = m.str("host").orEmpty().take(64),
                    caps = m.arr("caps")?.strings()?.toSet() ?: emptySet(),
                    launch = m.arr("launch")?.strings()?.take(32) ?: emptyList(),
                )
            )
            "state" -> listOf( // v1 companion
                Incoming.State(m.str("app").orEmpty(), m.float("cpu") ?: 0f, m.int("idle") ?: 0),
                Incoming.NowPlaying(nullableString(m, "now_playing")),
            )
            "event" -> listOfNotNull(event(m))
            else -> emptyList()
        }
    }

    private fun nullableString(o: JsonObject, key: String): String? =
        if (o[key] == null || o[key] is kotlinx.serialization.json.JsonNull) null else o.str(key)?.take(120)

    private fun event(m: JsonObject): Incoming? {
        val source = m.str("source") ?: return null
        val kind = m.str("kind") ?: return null
        val p = m.obj("payload") ?: JsonObject(emptyMap())
        val unknown = Incoming.Unknown(source, kind)
        return when (source to kind) {
            "system" to "state" -> Incoming.State(p.str("app").orEmpty(), p.float("cpu") ?: 0f, p.int("idle") ?: 0)
            "media" to "now_playing" -> Incoming.NowPlaying(nullableString(p, "title"))
            "input" to "typing" -> Incoming.Typing((p.int("cpm") ?: 0).coerceAtLeast(0))
            "input" to "cursor" -> Incoming.Cursor(
                (p.float("x") ?: 0f).coerceIn(-1f, 1f), (p.float("y") ?: 0f).coerceIn(-1f, 1f))
            "audio" to "level" -> Incoming.Audio((p.float("level") ?: 0f).coerceIn(0f, 1f))
            "audio" to "mic" -> p.bool("muted")?.let { Incoming.Mic(it) } ?: unknown
            "system" to "battery" -> {
                val pct = p.int("percent") ?: return unknown
                Incoming.Battery(pct.coerceIn(0, 100), p.bool("plugged") ?: false)
            }
            "system" to "temps" -> Incoming.Temps(p.float("cpu"), p.float("gpu"), p.float("gpu_load"))
            "system" to "download" -> Incoming.Download(p.str("ext")?.take(8) ?: "file")
            "macros" to "layout" -> Incoming.Macros(
                app = p.str("app").orEmpty(),
                title = p.str("title").orEmpty().take(32),
                buttons = p.arr("buttons")?.mapNotNull { b ->
                    val o = b as? JsonObject ?: return@mapNotNull null
                    val id = o.str("id") ?: return@mapNotNull null
                    MacroButton(id, (o.str("label") ?: id).take(24))
                }?.take(16) ?: emptyList(),
            )
            "smart" to "comment" -> p.str("text")?.take(120)?.let { Incoming.Smart(it) } ?: unknown
            "diary" to "days" -> Incoming.Diary(com.king.buddy.core.diary.parseDiaryDays(p))
            else -> if (source == "hook" && kind in HOOK_KINDS) {
                val status = p.str("status") ?: "done"
                if (status in HOOK_STATUS) Incoming.Hook(kind, status, p.str("label")?.take(24)) else unknown
            } else unknown
        }
    }

    fun auth(token: String): String = buildJsonObject {
        put("type", "auth")
        put("token", token)
        put("v", VERSION)
        put("client", "android")
        putJsonArray("caps") { CLIENT_CAPS.forEach { add(it) } }
    }.toString()

    fun cmd(name: String, arg: String? = null): String = buildJsonObject {
        put("type", "cmd")
        put("name", name)
        if (arg != null) put("arg", arg)
    }.toString()

    fun diaryRequest(since: String?, limit: Int): String = buildJsonObject {
        put("type", "diary")
        if (since != null) put("since", since)
        put("limit", limit)
    }.toString()

    fun subscribe(topics: Collection<String>): String = buildJsonObject {
        put("type", "subscribe")
        putJsonArray("topics") { topics.sorted().forEach { add(JsonPrimitive(it)) } }
    }.toString()
}
