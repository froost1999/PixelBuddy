package com.king.buddy.core.weather

import com.king.buddy.core.arr
import com.king.buddy.core.float
import com.king.buddy.core.int
import com.king.buddy.core.num
import com.king.buddy.core.obj
import com.king.buddy.core.parseObject
import com.king.buddy.core.str
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder

data class WeatherNow(val tempC: Float, val code: Int, val condition: String, val isDay: Boolean, val fetchedMs: Long)
data class Place(val lat: Double, val lon: Double, val name: String)

/** Open-Meteo: free, no API key. You type a city once; no location permission needed. */
object WeatherApi {
    fun geocodeUrl(city: String) =
        "https://geocoding-api.open-meteo.com/v1/search?count=1&language=en&format=json&name=" +
            URLEncoder.encode(city.trim(), "UTF-8")

    fun forecastUrl(lat: Double, lon: Double) =
        "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,is_day"

    /** WMO weather code -> one of clear, partly, cloud, fog, drizzle, rain, snow, storm. */
    fun condition(code: Int): String = when (code) {
        0 -> "clear"
        1, 2 -> "partly"
        3 -> "cloud"
        45, 48 -> "fog"
        in 51..57 -> "drizzle"
        in 61..67, in 80..82 -> "rain"
        in 71..77, 85, 86 -> "snow"
        in 95..99 -> "storm"
        else -> "cloud"
    }

    fun emoji(condition: String, isDay: Boolean): String = when (condition) {
        "clear" -> if (isDay) "☀️" else "🌙"
        "partly" -> if (isDay) "⛅" else "☁️"
        "fog" -> "🌫️"
        "drizzle" -> "🌦️"
        "rain" -> "🌧️"
        "snow" -> "❄️"
        "storm" -> "⛈️"
        else -> "☁️"
    }

    fun parseForecast(text: String, nowMs: Long): WeatherNow? {
        val cur = parseObject(text)?.obj("current") ?: return null
        val code = cur.int("weather_code") ?: return null
        val temp = cur.float("temperature_2m") ?: return null
        return WeatherNow(temp, code, condition(code), (cur.int("is_day") ?: 1) == 1, nowMs)
    }

    fun parseGeocode(text: String): Place? {
        val first = parseObject(text)?.arr("results")?.firstOrNull() as? JsonObject ?: return null
        val lat = first.num("latitude") ?: return null
        val lon = first.num("longitude") ?: return null
        val name = listOfNotNull(first.str("name"), first.str("country_code")).joinToString(", ")
        return Place(lat, lon, name)
    }
}
