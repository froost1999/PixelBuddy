package com.king.buddy.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Small, null-safe readers over kotlinx JsonElement, shared by every parser in core/. */
val BuddyJson: Json = Json { ignoreUnknownKeys = true; prettyPrint = true }

fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
fun JsonObject.int(key: String): Int? = num(key)?.toInt()
fun JsonObject.float(key: String): Float? = num(key)?.toFloat()
fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

fun JsonArray.strings(): List<String> = mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

fun parseObject(text: String): JsonObject? = try {
    BuddyJson.parseToJsonElement(text) as? JsonObject
} catch (e: Exception) {
    null
}

/** "#RRGGBB" or "#AARRGGBB" -> ARGB as Long, or null. */
fun parseColor(s: String?): Long? {
    if (s == null || !s.startsWith("#")) return null
    val hex = s.substring(1)
    return try {
        when (hex.length) {
            6 -> 0xFF000000L or hex.toLong(16)
            8 -> hex.toLong(16)
            else -> null
        }
    } catch (e: NumberFormatException) {
        null
    }
}
