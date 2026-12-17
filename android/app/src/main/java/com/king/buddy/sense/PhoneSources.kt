package com.king.buddy.sense

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.app.Notification
import androidx.core.content.ContextCompat
import com.king.buddy.BuddyApplication
import com.king.buddy.core.weather.Place
import com.king.buddy.core.weather.WeatherApi
import com.king.buddy.core.weather.WeatherNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Open-Meteo weather for the city you typed in Settings. */
class WeatherRepository {
    private val http = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()
    private val _now = MutableStateFlow<WeatherNow?>(null)
    val now: StateFlow<WeatherNow?> = _now.asStateFlow()

    private suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun geocode(city: String): Place? = get(WeatherApi.geocodeUrl(city))?.let(WeatherApi::parseGeocode)

    suspend fun refresh(lat: Double, lon: Double) {
        get(WeatherApi.forecastUrl(lat, lon))?.let { WeatherApi.parseForecast(it, System.currentTimeMillis()) }
            ?.let { _now.value = it }
    }
}

/** Upcoming meetings from the phone calendar. Reads only start times, never titles. */
class CalendarWatcher(private val context: Context) {
    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** (event instance id, minutes until it starts) for timed events starting within [windowMin]. */
    fun upcoming(nowMs: Long, windowMin: Int = 10): List<Pair<Long, Int>> {
        if (!hasPermission()) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, nowMs)
            ContentUris.appendId(it, nowMs + windowMin * 60_000L)
        }.build()
        val projection = arrayOf(CalendarContract.Instances._ID, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY)
        val out = mutableListOf<Pair<Long, Int>>()
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(2) != 0) continue
                    val begin = c.getLong(1)
                    if (begin >= nowMs) out += c.getLong(0) to ((begin - nowMs) / 60_000L).toInt()
                }
            }
        } catch (e: Exception) { // no permission, or a calendar provider that misbehaves
            return emptyList()
        }
        return out
    }
}

/**
 * Lets the buddy perk up when Discord/WhatsApp/etc. ping. Only the app's package name is
 * used: notification text never leaves this method. Needs "Notification access" in Settings.
 */
class NotificationMirror : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.isOngoing || sbn.packageName == packageName) return
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        (application as BuddyApplication).graphOrNull?.onPhoneNotification(sbn.packageName)
    }
}
