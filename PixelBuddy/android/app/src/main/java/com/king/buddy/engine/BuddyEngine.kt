package com.king.buddy.engine

import com.king.buddy.Graph
import com.king.buddy.core.audio.Babble
import com.king.buddy.core.brain.RuleEngine
import com.king.buddy.core.brain.Signals
import com.king.buddy.core.diary.BuddyLog
import com.king.buddy.core.diary.DiaryMath
import com.king.buddy.core.diary.DiaryRecorder
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.diary.DiarySync
import com.king.buddy.core.diary.DiaryTick
import com.king.buddy.core.engine.Frame
import com.king.buddy.core.engine.MoodDirector
import com.king.buddy.core.engine.Triggers
import com.king.buddy.core.focus.Focus
import com.king.buddy.core.focus.FocusConfig
import com.king.buddy.core.focus.FocusEvent
import com.king.buddy.core.focus.FocusState
import com.king.buddy.core.geometry.PetZone
import com.king.buddy.core.needs.Needs
import com.king.buddy.core.needs.NeedsMath
import com.king.buddy.core.needs.TickContext
import com.king.buddy.core.protocol.Incoming
import com.king.buddy.core.protocol.Topic
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.core.settings.Mode
import com.king.buddy.core.skins.Outfit
import com.king.buddy.core.skins.Skins
import com.king.buddy.core.skins.Species
import com.king.buddy.core.weather.WeatherNow
import com.king.buddy.core.wellness.Wellness
import com.king.buddy.core.wellness.WellnessConfig
import com.king.buddy.core.wellness.WellnessState
import com.king.buddy.net.Link
import com.king.buddy.net.PcState
import com.king.buddy.sense.PhoneState
import com.king.buddy.widget.BuddyWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import androidx.glance.appwidget.updateAll

/** Everything the screens, dream, tile and widget draw from. */
data class BuddyUi(
    val frame: Frame,
    val bodyColor: Long,
    val species: Species,
    val outfit: Outfit?,
    val needs: Needs,
    val link: Link,
    val pc: PcState,
    val pcName: String?,
    val caps: Set<String>,
    val phone: PhoneState,
    val weather: WeatherNow?,
    val mode: Mode,
    val error: String?,
) {
    val online get() = link == Link.ONLINE
}

/**
 * Ticks twice a second while anything is on screen (every 30 s otherwise), gathers all
 * the signals, asks the rules which mood to show, and fires reactions for events.
 * Runs on the main thread, so the state below needs no locking.
 */
class BuddyEngine(private val g: Graph) {
    private val director = MoodDirector()
    private val _mode = MutableStateFlow(Mode.HOME)
    val mode: StateFlow<Mode> = _mode.asStateFlow()
    private var modeAuto = false
    private val _focus = MutableStateFlow(FocusState())
    val focus: StateFlow<FocusState> = _focus.asStateFlow()

    private var wellness = WellnessState()
    private var lastNeedsTick = 0L
    private var wasTogether = false
    private var wasCharging: Boolean? = null
    private var lastLevel = 0
    private var lastCalendarCheck = 0L
    private val calendarSeen = mutableSetOf<Long>()
    private var lastNotifyMs = 0L
    private var lastWidgetMs = 0L
    private var lastSignals = Signals()
    private var wasVisible = false
    private var lastBaseMood: String? = null
    private var lastBabbleMs = 0L
    private val recorder = DiaryRecorder()
    private val diarySync = DiarySync()
    private var lastDiaryMs = 0L
    private var diaryForce = false
    private var sleepStartMs: Long? = null
    var lastTouchMs = 0L
        private set

    private val _ui = MutableStateFlow(compose(System.currentTimeMillis(), Signals()))
    val ui: StateFlow<BuddyUi> = _ui.asStateFlow()

    fun start(active: () -> Boolean) {
        g.main.launch {
            while (true) {
                val on = active()
                step(System.currentTimeMillis(), on)
                delay(if (on) 500 else 30_000)
            }
        }
        g.main.launch { g.client.events.collect { onPcEvent(it) } }
        g.main.launch {
            g.sensors.shakes.collect {
                if (g.settings.value.shake) {
                    react(Triggers.SHAKE)
                    log { it.copy(shakes = it.shakes + 1) }
                }
            }
        }
        g.main.launch { ui.map { it.frame.mood.id to it.frame.line }.distinctUntilChanged().collect { refreshWidget(false) } }
    }

    private fun today(): String = LocalDate.now().toString()
    private fun focusCfg(s: BuddySettings) = FocusConfig(s.focusWork, s.focusShort, s.focusLong)

    // ------------------------------------------------------------------ the loop
    private fun signals(now: LocalDateTime): Signals {
        val s = g.settings.value
        val pc = g.client.state.value
        val online = g.client.link.value == Link.ONLINE
        val phone = g.sensors.state.value
        val needs = g.needs.value
        val mode = _mode.value
        return Signals(
            online = online, app = pc.app, cpu = pc.cpu, idle = pc.idle, nowPlaying = pc.nowPlaying != null,
            typingCpm = pc.typingCpm, pcBattery = pc.battery?.percent, pcPlugged = pc.battery?.plugged,
            cpuTemp = pc.temps?.cpu, gpuTemp = pc.temps?.gpu,
            hour = now.hour, month = now.monthValue, day = now.dayOfMonth,
            phoneBattery = phone.battery, phoneCharging = phone.charging,
            dark = phone.dark && s.lightSensor && g.visible, faceDown = phone.faceDown && g.visible,
            energy = needs.energy, hunger = needs.hunger, happiness = needs.happiness,
            weather = g.weather.now.value?.condition, mode = mode.id,
            distracted = mode == Mode.FOCUS && online && RuleEngine.inGroup(g.brain.value, pc.app, "distractions"),
        )
    }

    private fun compose(nowMs: Long, sig: Signals): BuddyUi {
        val s = g.settings.value
        val pack = g.skins.value
        val needs = g.needs.value
        val frame = director.frame(g.brain.value, sig, s.name, s.personality, nowMs)
        val species = Skins.speciesFor(pack, s.species, needs.level)
        val pc = g.client.current
        val date = LocalDate.now()
        return BuddyUi(
            frame = frame,
            bodyColor = Skins.bodyColor(frame.mood.color, species),
            species = species,
            outfit = Skins.outfitFor(pack, s.outfit, needs.level, date.monthValue, date.dayOfMonth),
            needs = needs,
            link = g.client.link.value,
            pc = g.client.state.value,
            pcName = g.client.hello.value?.host ?: pc?.name,
            caps = g.client.hello.value?.caps ?: emptySet(),
            phone = g.sensors.state.value,
            weather = g.weather.now.value,
            mode = _mode.value,
            error = g.client.error.value,
        )
    }

    private fun refresh() {
        _ui.value = compose(System.currentTimeMillis(), lastSignals)
    }

    private fun step(nowMs: Long, active: Boolean) {
        val now = LocalDateTime.now()
        val s = g.settings.value
        val pc = g.client.state.value
        val online = g.client.link.value == Link.ONLINE
        val phone = g.sensors.state.value

        if (lastNeedsTick == 0L || nowMs - lastNeedsTick >= 60_000) tickNeeds(nowMs)

        val visibleNow = g.visible
        if (visibleNow && !wasVisible) react(Triggers.HELLO) // morning / missed-you below can take over
        wasVisible = visibleNow

        val together = online && pc.idle < 300
        if (together && !wasTogether) {
            if (NeedsMath.missedYou(g.needs.value, nowMs)) react(Triggers.MISSED_YOU)
            g.needs.update { it.copy(lastSeenMs = nowMs) }
        }
        wasTogether = together

        if (wasCharging == false && phone.charging && g.visible) react(Triggers.PLUGGED)
        wasCharging = phone.charging

        if (g.visible && now.hour in 6..10 && g.needs.value.morningDay != today()) {
            g.needs.update { it.copy(morningDay = today()) }
            react(Triggers.MORNING)
        }

        val (w, nudge) = Wellness.tick(
            wellness, WellnessConfig(s.wellnessEyes, s.wellnessWater, s.wellnessPosture), nowMs,
            active = online && pc.idle < 60,
        )
        wellness = w
        if (nudge != null) {
            react(nudge)
            log { it.copy(nudges = DiaryMath.bump(it.nudges, nudge)) }
            if (s.sounds) g.sound.boop()
        }

        val (f, ev) = Focus.tick(_focus.value, focusCfg(s), nowMs, today())
        _focus.value = f
        when (ev) {
            FocusEvent.WORK_DONE -> {
                g.needs.update(NeedsMath::focusDone)
                val sec = focusCfg(s).workMin * 60
                log { it.copy(focus = it.focus + 1, focusSec = it.focusSec + sec) }
                react(Triggers.FOCUS_DONE)
                if (s.sounds) g.sound.chime()
                if (s.haptics) g.sound.buzz()
            }
            FocusEvent.BREAK_DONE -> {
                react(Triggers.BREAK_DONE)
                if (s.sounds) g.sound.chime()
            }
            null -> Unit
        }

        if (s.calendar && active && nowMs - lastCalendarCheck >= 60_000) {
            lastCalendarCheck = nowMs
            g.io.launch {
                val soon = g.calendar.upcoming(nowMs)
                withContext(Dispatchers.Main) {
                    soon.firstOrNull { it.second <= 5 && calendarSeen.add(it.first) }?.let {
                        react(Triggers.CALENDAR, mapOf("minutes" to maxOf(1, it.second).toString()))
                        if (s.sounds) g.sound.chime()
                    }
                }
            }
        }

        checkLevel()

        g.client.setTopics(buildSet {
            add(Topic.TEMPS)
            if (s.eyesFollowCursor && g.visible) add(Topic.CURSOR)
            if (s.beatSync && pc.nowPlaying != null && g.visible) add(Topic.AUDIO)
        })

        lastSignals = signals(now)
        val ui = compose(nowMs, lastSignals)
        _ui.value = ui
        // Say the new line out loud when the mood itself changes (not on every rotation), at most every 20 s.
        if (ui.frame.reaction == null && ui.frame.baseMoodId != lastBaseMood) {
            if (lastBaseMood != null && nowMs - lastBabbleMs > 20_000) speak(ui)
            lastBaseMood = ui.frame.baseMoodId
        }
        recordDiary(nowMs, now, active, ui)
    }

    // ------------------------------------------------------------------ the diary
    private fun log(change: (BuddyLog) -> BuddyLog) =
        g.diary.update(today(), change = change)

    private fun pcKeepsDiary(): Boolean =
        g.client.link.value == Link.ONLINE && g.client.hello.value?.caps?.contains("diary") == true

    /** Adds this tick's seconds to today's page, keeps the PC's diary in sync, and does the evening recap. */
    private fun recordDiary(nowMs: Long, now: LocalDateTime, active: Boolean, ui: BuddyUi) {
        val dt = if (active && lastDiaryMs != 0L) nowMs - lastDiaryMs else 0L
        lastDiaryMs = if (active) nowMs else 0L
        if (!active) return
        val pc = g.client.state.value
        val needs = g.needs.value
        val w = g.weather.now.value
        val tick = DiaryTick(
            hour = now.hour, minuteOfDay = now.hour * 60 + now.minute, moodId = ui.frame.baseMoodId,
            online = ui.online, pcHasDiary = pcKeepsDiary(), app = pc.app, idle = pc.idle,
            typingCpm = pc.typingCpm, nowPlaying = pc.nowPlaying, xp = needs.xp, level = needs.level,
            weather = w?.condition, tempC = w?.tempC,
        )
        log { recorder.tick(it, tick, dt) }

        val hello = g.client.hello.value
        diarySync.due(hello, pcKeepsDiary(), g.visible, now.toLocalDate(), nowMs, force = diaryForce)?.let { (since, limit) ->
            g.client.requestDiary(since, limit)
        }
        diaryForce = false

        val date = today()
        if (ui.frame.reaction == null && now.hour >= 20 && g.visible && !g.diary.log(date).recapped) {
            val activeSec = g.diary.view(date).activity.activeSec
            if (DiaryMath.recapDue(g.diary.log(date), activeSec, now.hour, g.visible)) {
                g.diary.update(date) { it.copy(recapped = true) }
                react(Triggers.RECAP, mapOf("time" to DiaryStats.duration(activeSec)))
            }
        }
    }

    /** The diary screen opened: fetch the PC's latest numbers now rather than in 5 minutes. */
    fun syncDiaryNow() {
        diaryForce = true
    }

    private fun endSleep(nowMs: Long) {
        val start = sleepStartMs ?: return
        sleepStartMs = null
        val sec = DiaryMath.sleepSeconds(start, nowMs)
        if (sec > 0) log { it.copy(sleepSec = it.sleepSec + sec) }
    }

    private fun speak(ui: BuddyUi) {
        val s = g.settings.value
        if (!s.babble || !s.sounds || !g.visible) return
        lastBabbleMs = System.currentTimeMillis()
        g.sound.babble(ui.frame.line, Babble.voiceFor(s.personality, ui.frame.mood))
    }

    /** Also called by the background worker every ~15 minutes. */
    fun tickNeeds(nowMs: Long) {
        lastNeedsTick = nowMs
        val now = LocalDateTime.now()
        val online = g.client.link.value == Link.ONLINE
        val resting = now.hour !in 7..22 || _mode.value == Mode.BEDSIDE ||
            (g.sensors.state.value.dark && g.settings.value.lightSensor && g.visible)
        val ctx = TickContext(nowMs, now.hour, now.minute, together = online && g.client.state.value.idle < 300, resting = resting)
        g.needs.update { NeedsMath.tick(it, ctx) }
        checkLevel()
    }

    private fun checkLevel() {
        val level = g.needs.value.level
        if (lastLevel == 0) {
            lastLevel = level
            return
        }
        if (level > lastLevel) {
            val unlocked = Skins.newlyUnlocked(g.skins.value, lastLevel, level)
            lastLevel = level
            if (unlocked.isNotEmpty()) react(Triggers.UNLOCK, mapOf("item" to unlocked.joinToString(", ")))
            else react(Triggers.LEVEL_UP, mapOf("level" to level.toString()))
            if (g.settings.value.sounds) g.sound.chime()
        }
    }

    private fun refreshWidget(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWidgetMs < 60_000) return
        lastWidgetMs = now
        g.io.launch { runCatching { BuddyWidget().updateAll(g.app) } }
    }

    // ------------------------------------------------------------------ reactions & input
    fun react(trigger: String, vars: Map<String, String> = emptyMap()) {
        val s = g.settings.value
        if (director.react(g.brain.value, trigger, vars + ("name" to s.name), System.currentTimeMillis())) {
            refresh()
            speak(_ui.value)
        }
    }

    /** New name: saved, and the buddy reacts to it (and says it). */
    fun rename(name: String) {
        g.settings.update { it.copy(name = name, named = true) }
        react(Triggers.RENAMED)
        refreshWidget(true)
    }

    private fun onPcEvent(e: Incoming) {
        val s = g.settings.value
        when (e) {
            is Incoming.Hook -> {
                react(Triggers.forHook(e), mapOf("label" to (e.label ?: "")))
                if (!pcKeepsDiary() && e.kind in setOf("build", "test", "task")) {
                    log { it.copy(seen = DiaryMath.addHook(it.seen, e.kind, e.status)) }
                }
                if (s.sounds) g.sound.boop(high = e.status != "fail")
                if (s.haptics && e.status == "fail") g.sound.buzz()
            }
            is Incoming.Download -> {
                react(Triggers.DOWNLOAD, mapOf("ext" to e.ext))
                if (!pcKeepsDiary()) log { it.copy(seen = it.seen.copy(downloads = it.seen.downloads + 1)) }
                if (s.sounds) g.sound.boop()
            }
            is Incoming.Smart -> react(Triggers.SMART, mapOf("text" to e.text))
            is Incoming.Diary -> g.diary.putPc(e.days)
            else -> Unit
        }
    }

    fun onNotification(pkg: String) {
        val s = g.settings.value
        if (!s.notifyMirror || !g.visible) return
        val app = g.brain.value.notifyApps[pkg] ?: return
        val now = System.currentTimeMillis()
        if (now - lastNotifyMs < 10_000) return
        lastNotifyMs = now
        react(Triggers.NOTIFICATION, mapOf("app" to app))
        log { it.copy(pings = DiaryMath.bump(it.pings, app)) }
        if (s.sounds) g.sound.boop()
    }

    fun touched() {
        lastTouchMs = System.currentTimeMillis()
    }

    fun pet(zone: PetZone?) {
        val now = System.currentTimeMillis()
        lastTouchMs = now
        g.needs.update { NeedsMath.pet(it, now) }
        react(zone?.trigger ?: Triggers.PET)
        log { it.copy(pets = it.pets + 1) }
        val s = g.settings.value
        if (s.sounds && !s.babble) g.sound.boop() // with the voice on, it "talks" instead of booping
        if (s.haptics) if (zone == PetZone.CHEEK) g.sound.purr() else g.sound.tap()
        checkLevel()
    }

    fun feed() {
        g.needs.update(NeedsMath::feed)
        react(Triggers.FED)
        log { it.copy(feeds = it.feeds + 1) }
        if (g.settings.value.sounds) g.sound.boop()
        checkLevel()
    }

    fun gameOver(score: Int) {
        g.needs.update { NeedsMath.played(it, score) }
        react(Triggers.GAME_OVER, mapOf("score" to score.toString()))
        log { it.copy(games = it.games + 1, bestGame = maxOf(it.bestGame, score)) }
        if (g.settings.value.sounds) g.sound.chime()
        checkLevel()
    }

    fun alarm() = react(Triggers.ALARM)

    fun wokeUp() {
        g.needs.update { NeedsMath.addXp(it, 5) }
        endSleep(System.currentTimeMillis())
        director.clearReaction()
        refresh()
    }

    fun send(name: String, arg: String? = null) {
        g.client.send(name, arg)
        if (g.settings.value.haptics) g.sound.tap()
    }

    fun setMode(m: Mode, auto: Boolean = false) {
        val old = _mode.value
        if (m == Mode.BEDSIDE && old != Mode.BEDSIDE) sleepStartMs = System.currentTimeMillis()
        if (old == Mode.BEDSIDE && m != Mode.BEDSIDE) endSleep(System.currentTimeMillis())
        _mode.value = m
        modeAuto = auto
        refresh()
    }

    /** Charging + landscape = on the desk stand: switch to desk mode, and back when undocked. */
    fun dockChanged(docked: Boolean, enabled: Boolean) {
        if (docked && enabled && _mode.value == Mode.HOME) setMode(Mode.DESK, auto = true)
        else if (!docked && modeAuto && _mode.value == Mode.DESK) setMode(Mode.HOME)
    }

    fun focusStart() { _focus.value = Focus.start(_focus.value, focusCfg(g.settings.value), System.currentTimeMillis(), today()) }
    fun focusPause() { _focus.value = Focus.pause(_focus.value, System.currentTimeMillis()) }
    fun focusResume() { _focus.value = Focus.resume(_focus.value, System.currentTimeMillis()) }
    fun focusSkip() { _focus.value = Focus.skip(_focus.value, focusCfg(g.settings.value), System.currentTimeMillis()) }
    fun focusStop() { _focus.value = Focus.stop(_focus.value) }
    fun focusConfig(): FocusConfig = focusCfg(g.settings.value)
}
