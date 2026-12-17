package com.king.buddy.core.pairing

import com.king.buddy.core.BuddyJson
import com.king.buddy.core.bool
import com.king.buddy.core.int
import com.king.buddy.core.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URLDecoder

/** One saved PC. [pin] is the pinned certificate fingerprint (null until first wss connect). */
data class PcProfile(
    val id: String,
    val name: String,
    val host: String,
    val port: Int = DEFAULT_PORT,
    val token: String,
    val tls: Boolean = true,
    val pin: String? = null,
) {
    val url: String
        get() {
            val h = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
            return (if (tls) "wss" else "ws") + "://" + h + ":" + port
        }

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id); put("name", name); put("host", host); put("port", port)
        put("token", token); put("tls", tls); if (pin != null) put("pin", pin)
    }

    companion object {
        const val DEFAULT_PORT = 8765

        fun fromJson(o: JsonObject): PcProfile? {
            val p = Pairing.manual(
                id = o.str("id") ?: return null,
                name = o.str("name") ?: "PC",
                host = o.str("host") ?: return null,
                port = o.int("port") ?: DEFAULT_PORT,
                token = o.str("token") ?: return null,
                tls = o.bool("tls") ?: false,
            ) ?: return null
            return p.copy(pin = Pairing.normalizePin(o.str("pin")))
        }
    }
}

object Pairing {
    private val HOST = Regex("^[A-Za-z0-9.:%\\[\\]-]{1,253}$")
    private val TOKEN = Regex("^[A-Za-z0-9_-]{4,64}$")
    private val PIN = Regex("^[0-9a-f]{64}$")

    fun validHost(h: String) = HOST.matches(h) && !h.startsWith("-") && !h.startsWith(".")
    fun validToken(t: String) = TOKEN.matches(t)
    fun normalizePin(fp: String?): String? =
        fp?.lowercase()?.replace(":", "")?.takeIf { PIN.matches(it) }

    fun manual(id: String, name: String, host: String, port: Int, token: String, tls: Boolean): PcProfile? {
        val h = host.trim().removePrefix("ws://").removePrefix("wss://").trimEnd('/')
        val t = token.trim()
        if (!validHost(h) || !validToken(t) || port !in 1..65535) return null
        return PcProfile(id, name.trim().take(40).ifBlank { h }, h, port, t, tls)
    }

    /** pixelbuddy://pair?host=..&port=..&token=..&tls=1&fp=..&name=.. -> profile, or null. */
    fun parseUri(text: String, id: String): PcProfile? {
        val uri = try { URI(text.trim()) } catch (e: Exception) { return null }
        if (!uri.scheme.equals("pixelbuddy", ignoreCase = true) || uri.authority != "pair") return null
        val q = (uri.rawQuery ?: return null).split('&').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else try {
                part.substring(0, i) to URLDecoder.decode(part.substring(i + 1), "UTF-8")
            } catch (e: Exception) { null }
        }.toMap()
        val tls = q["tls"] == "1"
        val base = manual(
            id = id,
            name = q["name"] ?: "PC",
            host = q["host"] ?: return null,
            port = q["port"]?.toIntOrNull() ?: PcProfile.DEFAULT_PORT,
            token = q["token"] ?: return null,
            tls = tls,
        ) ?: return null
        val fp = q["fp"]
        if (fp != null && normalizePin(fp) == null) return null // a malformed pin is a broken QR, not "no pin"
        return base.copy(pin = if (tls) normalizePin(fp) else null)
    }

    fun listToJson(list: List<PcProfile>): String =
        BuddyJson.encodeToString(JsonArray.serializer(), buildJsonArray { list.forEach { add(it.toJson()) } })

    fun listFromJson(text: String?): List<PcProfile> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            (BuddyJson.parseToJsonElement(text) as? JsonArray)
                ?.mapNotNull { (it as? JsonObject)?.let(PcProfile::fromJson) } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}
