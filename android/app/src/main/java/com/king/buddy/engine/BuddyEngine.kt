package com.king.buddy.engine

import com.king.buddy.Graph
import com.king.buddy.core.audio.Babble
import com.king.buddy.core.brain.RuleEngine
import com.king.buddy.core.care.FeedOutcome
import com.king.buddy.core.care.Feeding
import com.king.buddy.core.care.Snacks
import com.king.buddy.core.brain.Signals
import com.king.buddy.core.diary.BuddyLog
import com.king.buddy.core.diary.DiaryMath
import com.king.buddy.core.diary.DiaryRecorder
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.diary.DiarySync
import com.king.buddy.core.diary.DiaryTick
import com.king.buddy.core.engine.Frame
import com.king.buddy.core.engine.Lines
import com.king.buddy.core.engine.MoodDirector
import com.king.buddy.core.engine.Triggers
import com.king.buddy.core.focus.Focus
import com.king.buddy.core.focus.FocusConfig
import com.king.buddy.core.focus.FocusEvent
import com.king.buddy.core.focus.FocusPhase
import com.king.buddy.core.focus.FocusState
import com.king.buddy.core.geometry.PetZone
import com.king.buddy.core.habits.Habit
import com.king.buddy.core.habits.Habits
import com.king.buddy.core.home.Room
import com.king.buddy.core.idle.IdleAnim
import com.king.buddy.core.idle.TouchBrain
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
import com.king.buddy.service.HabitNotifier
import com.king.buddy.widget.BuddyWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import androidx.glance.appwidget.updateAll
import kotlin.random.Random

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

/** Something the bunny should do with its body (and, for munching, which snack). */
data class ActRequest(val anim: IdleAnim, val snack: String? = null)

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
    private var lastHabitCheck = 0L
    private var lastStrokeLineMs = 0L
    private var strokeCarryMs = 0L

    /** Body language for the bunny on screen: munching, binkies after good news, a thump at a failed build… */
    private val _acts = MutableSharedFlow<List<ActRequest>>(extraBufferCapacity = 8)
    val acts: SharedFlow<List<ActRequest>> = _acts.asSharedFlow()
    private fun play(vararg a: ActRequest) { _acts.tryEmit(a.toList()) }

    /** The habit the bunny just reminded you about (shows Done / Later on the home screen). */
    private val _habit = MutableStateFlow<Habit?>(null)
    val pendingHabit: StateFlow<Habit?> = _habit.asStateFlow()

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

    /** Which "linesWhen" moments apply: time of day, weekday, weather. */
    private fun moment(now: LocalDateTime): Set<String> {
        val w = g.weather.now.value
        return Lines.context(now.hour, now.dayOfWeek.value, w?.condition, w?.tempC)
    }

    private fun baseVars(now: LocalDateTime): Map<String, String> = Lines.baseVars(g.settings.value.name, now.hour, now.dayOfWeek.value)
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
        val now = LocalDateTime.now()
        val frame = director.frame(g.brain.value, sig, s.name, s.personality, nowMs, moment(now), baseVars(now))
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
            wellness, WellnessConfig(eyes = s.wellnessEyes, water = false, posture = s.wellnessPosture), nowMs, // water is a habit reminder now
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
                val tag = f.tag
                log { it.copy(focus = it.focus + 1, focusSec = it.focusSec + sec, focusTags = if (tag.isEmpty()) it.focusTags else DiaryMath.bump(it.focusTags, tag, sec)) }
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
        if (nowMs - lastHabitCheck >= 30_000) {
            lastHabitCheck = nowMs
            checkHabits(nowMs)
        }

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
            val unlocked = Skins.newlyUnlocked(g.skins.value, lastLevel, level) +
                Room.newlyUnlocked(lastLevel, level) + Snacks.newlyUnlocked(lastLevel, level)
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
        val now = LocalDateTime.now()
        if (director.react(g.brain.value, trigger, baseVars(now) + vars, System.currentTimeMillis(), moment(now))) {
            refresh()
            speak(_ui.value)
            BODY[trigger]?.let { play(ActRequest(it)) }
        }
    }

    /** The bunny says what it's doing by itself ("*washes face*"), without changing its mood. */
    fun narrate(act: IdleAnim) {
        if (!g.visible || Random.nextFloat() > 0.75f) return
        val now = LocalDateTime.now()
        if (director.narrate(g.brain.value, act.name.lowercase(), baseVars(now), System.currentTimeMillis(), act.durationMs.coerceIn(2500, 5000))) refresh()
    }

    /** The bunny did something worth a diary line (a binky you got to see). */
    fun sawAct(act: IdleAnim) {
        if (act == IdleAnim.BINKY) log { it.copy(binkies = it.binkies + 1) }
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

    /** A tap on the bunny. [act] is how its body answered (from [TouchBrain]): a flop gets its own line. */
    fun pet(zone: PetZone?, act: IdleAnim? = null) {
        val now = System.currentTimeMillis()
        lastTouchMs = now
        g.needs.update { NeedsMath.pet(it, now) }
        react(if (zone != null && act != null) TouchBrain.trigger(zone, act) else zone?.trigger ?: Triggers.PET)
        log { it.copy(pets = it.pets + 1, flops = it.flops + if (act == IdleAnim.FLOP) 1 else 0) }
        val s = g.settings.value
        if (s.sounds && !s.babble) g.sound.boop() // with the voice on, it "talks" instead of booping
        if (s.haptics) when (act) {
            IdleAnim.BLISS, IdleAnim.CHIN, IdleAnim.FLOP -> g.sound.purr() // a soft tooth purr
            else -> g.sound.tap()
        }
        checkLevel()
    }

    /** Stroking (a finger dragged across the bunny). Counts as a pet every 1.5 s; speaks now and then. */
    fun stroke(dtMs: Long, act: IdleAnim) {
        val now = System.currentTimeMillis()
        lastTouchMs = now
        strokeCarryMs += dtMs.coerceIn(0, 200)
        if (strokeCarryMs >= 1500) {
            strokeCarryMs = 0
            g.needs.update { NeedsMath.pet(it, now) }
            log { it.copy(pets = it.pets + 1) }
            checkLevel()
        }
        val s = g.settings.value
        if (act == IdleAnim.FLOP) {
            react(Triggers.FLOP)
            log { it.copy(flops = it.flops + 1) }
            if (s.haptics) g.sound.purr()
        } else if (now - lastStrokeLineMs > 3500 && director.reacting == null) {
            lastStrokeLineMs = now
            react(Triggers.STROKE)
            if (s.haptics) g.sound.purr()
        }
    }

    /** Offers a snack. The bunny may love it, find it "meh", be too full, or say no to a 4th treat today. */
    fun feed(snackId: String): FeedOutcome {
        val snack = Snacks.byId(snackId) ?: return FeedOutcome.LOCKED
        val r = Feeding.feed(g.needs.value, g.pantry.value, snack, today())
        g.pantry.update { r.pantry }
        if (r.ate) {
            g.needs.update { r.needs }
            log { it.copy(feeds = it.feeds + 1, snacks = DiaryMath.bump(it.snacks, snack.id)) }
            val fav = r.outcome == FeedOutcome.FAVOURITE || r.outcome == FeedOutcome.FOUND_FAVOURITE
            if (fav) play(ActRequest(IdleAnim.MUNCH, snack.id), ActRequest(IdleAnim.BINKY)) else play(ActRequest(IdleAnim.MUNCH, snack.id))
        }
        react(r.outcome.trigger, mapOf("snack" to snack.name.lowercase()))
        if (g.settings.value.sounds) g.sound.boop()
        checkLevel()
        return r.outcome
    }

    // ------------------------------------------------------------------ habits
    private fun habitQuiet(): Boolean =
        (_focus.value.phase == FocusPhase.WORK && _focus.value.running) || _mode.value == Mode.MEETING || _mode.value == Mode.BEDSIDE

    /** Reminds you about water / stretching / a walk when one is due (in the app, or as a notification). */
    fun checkHabits(nowMs: Long) {
        val s = g.settings.value
        if (!s.habits) return
        val now = LocalDateTime.now()
        g.habits.update { Habits.rollDay(it, today()) }
        val cfg = s.habitsConfig()
        val dayStart = now.toLocalDate().atTime(cfg.fromHour.coerceIn(0, 23), 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val h = Habits.due(cfg, g.habits.value, nowMs, now.hour, dayStart, habitQuiet()) ?: return
        g.habits.update { Habits.reminded(it, h, nowMs) }
        _habit.value = h
        react(Triggers.habit(h.id), mapOf("count" to g.habits.value.count(h).toString(), "goal" to cfg.plan(h).goal.toString()))
        if (g.visible) {
            if (s.sounds) g.sound.boop()
        } else {
            HabitNotifier.show(g.app, h, "${h.emoji} ${s.name}", _ui.value.frame.line)
        }
    }

    fun habitDone(h: Habit) {
        val now = System.currentTimeMillis()
        g.habits.update { Habits.done(it, h, now, today()) }
        _habit.value = null
        runCatching { HabitNotifier.cancel(g.app) }
        log { it.copy(habits = DiaryMath.bump(it.habits, h.id)) }
        g.needs.update { NeedsMath.addXp(it, 2) }
        val goal = g.settings.value.habitsConfig().plan(h).goal
        val count = g.habits.value.count(h)
        react(if (count == goal) Triggers.GOAL_DONE else Triggers.HABIT_DONE,
            mapOf("habit" to "${h.emoji} ${h.label}", "count" to count.toString(), "goal" to goal.toString()))
        checkLevel()
    }

    fun habitSnooze(h: Habit) {
        g.habits.update { Habits.snooze(it, h, System.currentTimeMillis()) }
        _habit.value = null
        runCatching { HabitNotifier.cancel(g.app) }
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

    fun focusStart() {
        _focus.value = Focus.start(_focus.value, focusCfg(g.settings.value), System.currentTimeMillis(), today(), tag = g.settings.value.focusTag)
    }

    /** What this focus is for. Changing it mid-session moves the whole session to the new tag. */
    fun setFocusTag(tag: String) {
        g.settings.update { it.copy(focusTag = tag) }
        _focus.value = _focus.value.copy(tag = tag)
    }

    /** A work session cut short: its minutes (5 or more) still go in the diary under its tag. */
    private fun logPartialFocus() {
        val st = _focus.value
        val ms = Focus.workedMs(st, focusCfg(g.settings.value), System.currentTimeMillis())
        if (ms < Focus.PARTIAL_MIN_MS) return
        val sec = (ms / 1000).toInt()
        val tag = st.tag
        log { it.copy(focusSec = it.focusSec + sec, focusTags = if (tag.isEmpty()) it.focusTags else DiaryMath.bump(it.focusTags, tag, sec)) }
        react(Triggers.FOCUS_LOGGED, mapOf("minutes" to DiaryStats.duration(sec), "tag" to tag.ifEmpty { "focus" }))
    }
    fun focusPause() { _focus.value = Focus.pause(_focus.value, System.currentTimeMillis()) }
    fun focusResume() { _focus.value = Focus.resume(_focus.value, System.currentTimeMillis()) }
    fun focusSkip() {
        logPartialFocus()
        _focus.value = Focus.skip(_focus.value, focusCfg(g.settings.value), System.currentTimeMillis())
    }

    fun focusStop() {
        logPartialFocus()
        _focus.value = Focus.stop(_focus.value)
    }
    fun focusConfig(): FocusConfig = focusCfg(g.settings.value)

    companion object {
        /** What the bunny does with its body when something happens. */
        private val BODY: Map<String, IdleAnim> = mapOf(
            Triggers.MISSED_YOU to IdleAnim.BINKY, Triggers.LEVEL_UP to IdleAnim.BINKY, Triggers.UNLOCK to IdleAnim.BINKY,
            Triggers.FOCUS_DONE to IdleAnim.BINKY, Triggers.GOAL_DONE to IdleAnim.BINKY, Triggers.RENAMED to IdleAnim.BINKY,
            "build_pass" to IdleAnim.BINKY, "test_pass" to IdleAnim.BINKY, "task_done" to IdleAnim.WIGGLE,
            "build_fail" to IdleAnim.THUMP, "test_fail" to IdleAnim.THUMP, Triggers.ALARM to IdleAnim.THUMP,
            Triggers.NOTIFICATION to IdleAnim.PERISCOPE, Triggers.CALENDAR to IdleAnim.PERISCOPE, "ping" to IdleAnim.PERISCOPE,
            Triggers.DOWNLOAD to IdleAnim.SNIFF, Triggers.PLUGGED to IdleAnim.SNIFF, Triggers.MORNING to IdleAnim.STRETCH,
            Triggers.HELLO to IdleAnim.WIGGLE, Triggers.FULL to IdleAnim.EAR_SHAKE, Triggers.TREAT_LIMIT to IdleAnim.EAR_SHAKE,
            "habit_water" to IdleAnim.NUDGE, "habit_stretch" to IdleAnim.STRETCH, "habit_walk" to IdleAnim.NUDGE,
            Triggers.HABIT_DONE to IdleAnim.WIGGLE, Triggers.FOCUS_LOGGED to IdleAnim.WIGGLE,
        )
    }
}
