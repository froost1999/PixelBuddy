package com.king.buddy

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.king.buddy.audio.SleepSounds
import com.king.buddy.audio.SoundFx
import com.king.buddy.core.care.Pantry
import com.king.buddy.core.habits.HabitState
import com.king.buddy.core.pairing.Pairing
import com.king.buddy.core.pairing.PcProfile
import com.king.buddy.data.BrainRepository
import com.king.buddy.data.DiaryStore
import com.king.buddy.data.NeedsStore
import com.king.buddy.data.PcStore
import com.king.buddy.data.SettingsStore
import com.king.buddy.data.SkinRepository
import com.king.buddy.data.SmallStore
import com.king.buddy.service.HabitNotifier
import com.king.buddy.engine.BuddyEngine
import com.king.buddy.net.BuddyClient
import com.king.buddy.net.Discovery
import com.king.buddy.sense.CalendarWatcher
import com.king.buddy.sense.PhoneSensors
import com.king.buddy.sense.WeatherRepository
import com.king.buddy.work.NeedsWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BuddyApplication : Application() {
    /**
     * Null only in "safe mode": the last run crashed, so nothing starts until you've seen the
     * report (CrashActivity). Background parts (service, widget, tile, worker) check this.
     */
    var graphOrNull: Graph? = null
        private set
    val graph: Graph
        get() = graphOrNull ?: throw IllegalStateException("Pixel Buddy is in safe mode after a crash")

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        runCatching { // needed even in safe mode, so a restarted service can show its notification
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_SERVICE, "Stay connected", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Keeps Pixel Buddy connected to your PC in the background"
                },
            )
        }
        runCatching { HabitNotifier.ensureChannel(this) }
        if (CrashLog.has(this)) return // safe mode: show the crash report first
        try {
            val g = Graph(this)
            graphOrNull = g // set before anything runs, so widgets and services see a ready buddy
            g.start()
            NeedsWorker.schedule(this)
        } catch (e: Throwable) {
            graphOrNull = null
            CrashLog.record(this, "main (start-up)", e)
        }
    }

    companion object {
        const val CHANNEL_SERVICE = "buddy_service"
    }
}

/**
 * The app-wide objects, shared by the activity, foreground service, screensaver, tile,
 * widget and worker, so they all show the same buddy over the same connection.
 */
class Graph(val app: Application) {
    val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings = SettingsStore(app)
    val pcs = PcStore(app)
    val brain = BrainRepository(app)
    val skins = SkinRepository(app)
    val needs = NeedsStore(app, io)
    val diary = DiaryStore(app, io)
    val pantry = SmallStore<Pantry>(app, io, "pantry.json", { Pantry.fromJson(it) }, { it.toJson() })
    val habits = SmallStore<HabitState>(app, io, "habits.json", { HabitState.fromJson(it) }, { it.toJson() }, delayMs = 300)
    val client = BuddyClient { id, pin -> main.launch { pcs.setPin(id, pin) } }
    val sensors = PhoneSensors(app)
    val weather = WeatherRepository()
    val calendar = CalendarWatcher(app)
    val sound = SoundFx(app)
    val sleep = SleepSounds()
    val discovery: Discovery by lazy { Discovery(app) }

    /** Who needs the buddy alive right now: "ui", "dream", "service", "tile". */
    private val holders = MutableStateFlow<Set<String>>(emptySet())
    val visible: Boolean get() = holders.value.any { it == "ui" || it == "dream" }

    val engine = BuddyEngine(this)

    fun acquire(tag: String) = holders.update { it + tag }
    fun release(tag: String) = holders.update { it - tag }

    fun activePc(): PcProfile? {
        val list = pcs.state.value
        return list.firstOrNull { it.id == settings.value.activePcId } ?: list.firstOrNull()
    }

    init {
        // Connect while anything needs the buddy; let go 15 s after the last one leaves.
        main.launch {
            combine(holders, pcs.state, settings.state.map { it.activePcId }.distinctUntilChanged()) { h, list, id ->
                h.isNotEmpty() to (list.firstOrNull { it.id == id } ?: list.firstOrNull())
            }.collectLatest { (wanted, pc) ->
                if (wanted && pc != null) {
                    client.connect(pc)
                } else {
                    delay(15_000)
                    client.disconnect()
                }
            }
        }
        // Sensors only while something is on screen.
        main.launch {
            holders.map { h -> h.any { it == "ui" || it == "dream" } }.distinctUntilChanged().collect { on ->
                if (on) sensors.start() else sensors.stop()
                if (!on) diary.flush() // off screen: write today's page now
            }
        }
        main.launch { settings.state.map { it.smart }.distinctUntilChanged().collect { client.setSmart(it) } }
        // Weather every 30 minutes while in use, and right away when the city changes.
        main.launch {
            combine(holders.map { it.isNotEmpty() }.distinctUntilChanged(),
                settings.state.map { it.weatherLat to it.weatherLon }.distinctUntilChanged()) { on, ll -> on to ll }
                .collectLatest { (on, ll) ->
                    val (lat, lon) = ll
                    while (on && lat != null && lon != null) {
                        weather.refresh(lat, lon)
                        delay(30 * 60_000L)
                    }
                }
        }
    }

    /** Starts the buddy's loop. Called once the app holds this Graph (not from init). */
    fun start() = engine.start { holders.value.isNotEmpty() }

    /** Handles a scanned QR / pixelbuddy:// link. Returns the saved PC, or null if it wasn't valid. */
    fun pairFromUri(text: String): PcProfile? {
        val pc = Pairing.parseUri(text, pcs.newId()) ?: return null
        val saved = pcs.upsert(pc)
        settings.update { it.copy(activePcId = saved.id) }
        return saved
    }

    fun savePc(pc: PcProfile): PcProfile {
        val saved = pcs.upsert(pc)
        settings.update { it.copy(activePcId = saved.id) }
        return saved
    }

    fun onPhoneNotification(pkg: String) {
        main.launch { engine.onNotification(pkg) }
    }
}
