package com.king.buddy.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.engine.Lines
import com.king.buddy.core.geometry.BuddyGeometry
import com.king.buddy.core.geometry.PetZone
import com.king.buddy.core.home.Room
import com.king.buddy.core.idle.IdleAnim
import com.king.buddy.core.idle.IdleDirector
import com.king.buddy.core.idle.IdleMood
import com.king.buddy.core.idle.IdlePlay
import com.king.buddy.core.idle.TouchBrain
import com.king.buddy.core.idle.Wander
import com.king.buddy.core.settings.Mode
import com.king.buddy.engine.ActRequest
import com.king.buddy.engine.BuddyUi
import com.king.buddy.net.Link
import com.king.buddy.ui.draw.BuddyLook
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt
import kotlin.random.Random

/** The rail's destinations. The four "buddy" ones also switch the engine's mode. */
private enum class Dest(val label: String, val icon: String) {
    HOME("Home", "🏠"), FOCUS("Focus", "🍅"), MEETING("Meeting", "🎧"), PC("PC", "💻"), DIARY("Diary", "📔"), SETTINGS("Settings", "⚙️"),
}

private val PC_MODES = listOf(Mode.MACROS, Mode.SLIDES, Mode.HUD)

private fun destFor(mode: Mode): Dest = when (mode) {
    Mode.FOCUS -> Dest.FOCUS
    Mode.MEETING -> Dest.MEETING
    in PC_MODES -> Dest.PC
    else -> Dest.HOME
}

/**
 * Landscape app shell (the activity is locked to landscape): a navigation rail on the
 * leading edge and the content beside it. Desk clock and Bedside take the whole screen.
 */
@Composable
fun BuddyRoot(graph: Graph, @Suppress("UNUSED_PARAMETER") activity: ComponentActivity) {
    val pcs by graph.pcs.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val ui by graph.engine.ui.collectAsState()
    val mode by graph.engine.mode.collectAsState()
    // "main" (home + the buddy modes), "diary", "settings", "setup", "rules"
    var screen by rememberSaveable { mutableStateOf(if (pcs.isEmpty()) "setup" else "main") }
    var lastPcMode by rememberSaveable { mutableStateOf(Mode.MACROS.id) }

    BackHandler(enabled = screen != "main" || mode != Mode.HOME) {
        when {
            screen == "rules" -> screen = "settings"
            screen != "main" -> screen = "main"
            else -> graph.engine.setMode(Mode.HOME)
        }
    }
    // Docked (charging) = desk clock, if you turned that on. The app is always landscape now.
    LaunchedEffect(ui.phone.charging, settings.autoDesk) {
        graph.engine.dockChanged(docked = ui.phone.charging, enabled = settings.autoDesk)
    }

    BuddyTheme {
        when {
            mode == Mode.DESK -> DeskScreen(graph, inDream = false, onExit = { graph.engine.setMode(Mode.HOME) })
            mode == Mode.BEDSIDE -> BedsideScreen(graph, onExit = { graph.engine.setMode(Mode.HOME) })
            else -> Row(Modifier.fillMaxSize().background(Cream).safeDrawingPadding()) {
                val current = when (screen) {
                    "diary" -> Dest.DIARY
                    "settings", "setup", "rules" -> Dest.SETTINGS
                    else -> destFor(mode)
                }
                Rail(current) { d ->
                    when (d) {
                        Dest.HOME -> { screen = "main"; graph.engine.setMode(Mode.HOME) }
                        Dest.FOCUS -> { screen = "main"; graph.engine.setMode(Mode.FOCUS) }
                        Dest.MEETING -> { screen = "main"; graph.engine.setMode(Mode.MEETING) }
                        Dest.PC -> { screen = "main"; graph.engine.setMode(Mode.of(lastPcMode)) }
                        Dest.DIARY -> screen = "diary"
                        Dest.SETTINGS -> screen = "settings"
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (screen) {
                        "setup" -> SetupScreen(graph, canClose = true, onDone = { screen = "main" })
                        "settings" -> SettingsScreen(graph, onPair = { screen = "setup" }, onRules = { screen = "rules" })
                        "rules" -> RulesEditor(graph, onBack = { screen = "settings" })
                        "diary" -> DiaryScreen(graph)
                        else -> BuddyHome(graph, ui, mode, onDiary = { screen = "diary" }) { m ->
                            lastPcMode = m.id
                            graph.engine.setMode(m)
                        }
                    }
                }
            }
        }
        if (!settings.named && mode != Mode.DESK && mode != Mode.BEDSIDE) NameDialog(graph, first = true, onDismiss = {})
    }
}

/** A slim navigation rail: big touch targets, emoji icons with labels, the current place highlighted. */
@Composable
private fun Rail(current: Dest, onPick: (Dest) -> Unit) {
    Column(
        Modifier
            .width(84.dp)
            .fillMaxHeight()
            .background(Color.White.copy(alpha = 0.7f))
            .padding(vertical = Space.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Dest.entries.filter { it != Dest.SETTINGS }.forEach { d -> RailItem(d, d == current) { onPick(d) } }
        }
        RailItem(Dest.SETTINGS, current == Dest.SETTINGS) { onPick(Dest.SETTINGS) }
    }
}

@Composable
private fun RailItem(d: Dest, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .width(76.dp)
            .heightIn(min = 56.dp)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .size(width = 56.dp, height = 32.dp)
                .background(if (selected) Blush else Color.Transparent, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(d.icon, fontSize = 20.sp) }
        Spacer(Modifier.height(2.dp))
        Text(d.label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = if (selected) Ink else InkMuted)
    }
}

// ====================================================================== home
@Composable
private fun BuddyHome(graph: Graph, ui: BuddyUi, mode: Mode, onDiary: () -> Unit, onPcMode: (Mode) -> Unit) {
    Row(Modifier.fillMaxSize().padding(Space.m), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Stage(graph, ui, Modifier.weight(1.15f).fillMaxHeight())
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Space.m),
        ) {
            when (destFor(mode)) {
                Dest.FOCUS -> Card(Modifier.fillMaxWidth()) { FocusPanel(graph) }
                Dest.MEETING -> Card(Modifier.fillMaxWidth()) { MeetingPanel(graph, ui) }
                Dest.PC -> PcTools(graph, ui, mode, onPcMode)
                else -> HomeSide(graph, ui, onDiary)
            }
        }
    }
}

/** Share of the stage the bunny's own area takes (the room's furniture is laid out to match). */
const val ROOM_COL = 0.62f

/**
 * The bunny's stage: its little room, the bunny on the left (hopping around), and a column
 * on the right with its name, the connection, what it's saying, and a habit reminder with
 * Done / Later when one is due.
 */
@Composable
private fun Stage(graph: Graph, ui: BuddyUi, modifier: Modifier) {
    val settings by graph.settings.state.collectAsState()
    val pending by graph.engine.pendingHabit.collectAsState()
    val moodColor by animateColorAsState(Color(ui.frame.mood.color), tween(700), label = "mood")
    Surface(modifier, shape = RoundedCornerShape(28.dp), color = Color.White, shadowElevation = 1.dp) {
        Box(Modifier.fillMaxSize()) {
            if (settings.room) RoomBackdrop(ui, settings, Modifier.matchParentSize())
            else Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(moodColor.copy(alpha = 0.42f), Color(0xFFFFF7F1)))))
            Row(Modifier.fillMaxSize()) {
                BuddyView(graph, ui, Modifier.weight(ROOM_COL).fillMaxHeight(), scale = 0.92f, wander = true)
                Column(
                    Modifier.weight(1f - ROOM_COL).fillMaxHeight().padding(top = Space.m, end = Space.m, bottom = Space.m),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    Pill("🐾 ${settings.name} · Lv ${ui.needs.level}")
                    ConnectionPill(ui)
                    Spacer(Modifier.weight(1f))
                    Bubble(ui.frame.line)
                    Spacer(Modifier.weight(1f))
                    pending?.let { HabitBanner(graph, it) }
                }
            }
        }
    }
}

@Composable
private fun ConnectionPill(ui: BuddyUi) {
    val (dot, text) = when (ui.link) {
        Link.ONLINE -> Leafy to "With ${ui.pcName ?: "your PC"}"
        Link.CONNECTING -> Amber to "Looking for ${ui.pcName ?: "your PC"}…"
        Link.OFFLINE -> Color(0xFFB0A8B9) to "PC not connected"
    }
    Pill(text, dot = dot)
    ui.error?.let { Text(it, fontSize = 12.sp, color = Alert, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

/** What the bunny is saying, in a soft speech bubble. */
@Composable
fun Bubble(text: String, modifier: Modifier = Modifier) {
    Crossfade(targetState = text, label = "line", modifier = modifier) { t ->
        Surface(shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 22.dp), color = Color.White, shadowElevation = 2.dp) {
            Text(t, Modifier.padding(horizontal = Space.l, vertical = Space.m), fontSize = 16.sp, lineHeight = 21.sp, color = Ink)
        }
    }
}

@Composable
private fun HomeSide(graph: Graph, ui: BuddyUi, onDiary: () -> Unit) {
    val version by graph.diary.version.collectAsState()
    val today = remember(version) { graph.diary.view(LocalDate.now().toString()) }
    CareCard(graph, ui)
    HabitsCard(graph)
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Today together", Modifier.weight(1f))
            TextButton(onClick = onDiary, modifier = Modifier.heightIn(min = 48.dp)) { Text("Diary →") }
        }
        val focus = today.buddy?.focusSec ?: 0
        Text(
            "⏱ ${DiaryStats.duration(today.activity.activeSec)} at the PC  ·  🍅 ${if (focus > 0) DiaryStats.duration(focus) else "no"} focus  ·  🫶 ${today.buddy?.pets ?: 0} pets",
            fontSize = 14.sp, color = Ink,
        )
    }
    Card(Modifier.fillMaxWidth()) {
        SectionTitle("Your PC")
        Text(
            if (!ui.online) "Start the companion on your PC to see what you're up to."
            else "💻 ${Lines.friendlyApp(ui.pc.app)}  ·  CPU ${ui.pc.cpu.roundToInt()}%" + (ui.pc.nowPlaying?.let { "\n🎵 $it" } ?: ""),
            fontSize = 14.sp, color = if (ui.online) Ink else InkMuted,
        )
        HomeControls(graph, ui)
    }
    Card(Modifier.fillMaxWidth()) {
        SectionTitle("Clock")
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            FilledTonalButton(onClick = { graph.engine.setMode(Mode.DESK) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("🕰️ Desk clock") }
            FilledTonalButton(onClick = { graph.engine.setMode(Mode.BEDSIDE) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("🌙 Bedside") }
        }
        Hint("Bedside dims the screen and counts your sleep for the diary.")
    }
}

/** Shortcuts, slides and stats for the PC, one at a time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PcTools(graph: Graph, ui: BuddyUi, mode: Mode, onPcMode: (Mode) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        listOf(Mode.MACROS to "⌨️ Shortcuts", Mode.SLIDES to "🖥️ Slides", Mode.HUD to "🌡️ Stats").forEach { (m, label) ->
            FilterChip(selected = mode == m, onClick = { onPcMode(m) }, label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
        }
    }
    Card(Modifier.fillMaxWidth()) {
        when (mode) {
            Mode.SLIDES -> SlidesPanel(graph, ui)
            Mode.HUD -> HudPanel(ui)
            else -> MacroPanel(graph, ui)
        }
    }
    if (!ui.online) Hint("These need the PC companion running and connected.")
}

// ====================================================================== the bunny itself
/**
 * Idle behaviours (grooming, a loaf, a binky, standing up to look around…) chosen while
 * nobody is touching the bunny, weighted by how it feels. [narrate]: say what it's doing.
 */
@Composable
fun rememberIdle(graph: Graph, ui: BuddyUi, enabled: Boolean = true, narrate: Boolean = false): IdlePlay? {
    val director = remember { IdleDirector() }
    var play by remember { mutableStateOf<IdlePlay?>(null) }
    val calm = enabled && ui.frame.mood.calm && ui.frame.reaction == null
    val needs by rememberUpdatedState(ui.needs)
    LaunchedEffect(calm) {
        while (true) {
            val now = System.currentTimeMillis()
            val every = graph.brain.value.personality(graph.settings.value.personality).idleEverySec
            val hour = LocalTime.now().hour
            val last = graph.engine.lastTouchMs
            val mood = IdleMood(
                sleepy = needs.energy < 30f || hour >= 23 || hour < 6,
                happy = needs.happiness >= 75f,
                untouchedMs = if (last == 0L) 0L else now - last,
            )
            val next = director.update(now, last, calm, every, mood)
            if (next != null && next !== play && narrate) graph.engine.narrate(next.anim)
            play = next
            delay(250)
        }
    }
    return play
}

/**
 * The interactive bunny. Tap a spot (head, ears, cheeks, nose, tummy, tail) and it answers
 * like a rabbit would; drag across its head to stroke it; drag next to it and it watches your
 * finger. With [wander] it hops around its room by itself, and comes over when you tap the floor.
 */
@Composable
fun BuddyView(
    graph: Graph,
    ui: BuddyUi,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    scale: Float = 1f,
    wander: Boolean = false,
) {
    val settings by graph.settings.state.collectAsState()
    val cursor by graph.client.cursor.collectAsState()
    val tilt by graph.sensors.tilt.collectAsState()
    val audio by graph.client.audio.collectAsState()
    val current by rememberUpdatedState(ui)
    var touchLook by remember { mutableStateOf<Offset?>(null) }
    var petTick by remember { mutableIntStateOf(0) }
    val touchBrain = remember { TouchBrain() }
    var act by remember { mutableStateOf<IdlePlay?>(null) } // touch answers and body language for events
    val queue = remember { ArrayDeque<ActRequest>() }
    val idle = rememberIdle(graph, ui, enabled = act == null, narrate = wander)
    val scope = rememberCoroutineScope()
    // hopping around the room
    val posX = remember { Animatable(0f) }  // -1 (far left) .. +1 (far right)
    val hop = remember { Animatable(0f) }
    var dir by remember { mutableFloatStateOf(0f) }
    var range by remember { mutableFloatStateOf(0f) } // px that posX = 1 means
    var hopping by remember { mutableStateOf(false) }

    fun start(a: IdleAnim, snack: String? = null) {
        act = IdlePlay(a, System.currentTimeMillis(), snack)
        if (a == IdleAnim.BINKY && wander) graph.engine.sawAct(a)
    }
    suspend fun hopTo(target: Float) {
        if (hopping || range <= 0f) return
        hopping = true
        val from = posX.value
        val steps = Wander.hops(target - from)
        dir = if (target > from) 1f else -1f
        for (i in 1..steps) {
            val to = from + (target - from) * i / steps
            hop.snapTo(0f)
            coroutineScope {
                launch { posX.animateTo(to, tween(380, easing = LinearEasing)) }
                hop.animateTo(1f, tween(380, easing = LinearEasing))
            }
            hop.snapTo(0f)
            delay(120)
        }
        dir = 0f
        hopping = false
    }

    if (interactive) {
        // body language the engine asks for (munching a snack, a binky for good news…), one after another
        LaunchedEffect(Unit) {
            graph.engine.acts.collect {
                queue.addAll(it)
                while (queue.size > 3) queue.removeFirst() // a burst of pings shouldn't queue a minute of periscoping
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                val now = System.currentTimeMillis()
                act?.let { if (it.done(now)) act = null }
                if (act == null && !hopping && queue.isNotEmpty()) queue.removeFirst().let { start(it.anim, it.snack) }
                delay(80)
            }
        }
    }
    if (wander) LaunchedEffect(Unit) {
        while (true) {
            delay(Random.nextLong(9_000, 22_000))
            val u = current
            val free = act == null && touchLook == null && u.mode == Mode.HOME && u.frame.mood.eyes != "sleepy" && u.frame.mood.motion != "hide"
            if (free) hopTo(Wander.next(posX.value, Random))
        }
    }

    val pcGaze = cursor?.takeIf { settings.eyesFollowCursor && ui.online }?.let { Offset(it.x, it.y) }
    val gaze = touchLook ?: pcGaze ?: if (settings.tiltEyes) Offset(tilt, 0f) else Offset.Zero
    val look = BuddyLook(
        mood = ui.frame.mood,
        body = Color(ui.bodyColor),
        species = ui.species,
        outfit = ui.outfit,
        musicOn = ui.online && ui.pc.nowPlaying != null,
        beat = if (settings.beatSync) audio else 0f,
        gaze = gaze,
        petTick = petTick,
        idle = act ?: idle,
        scale = scale,
        aura = Color(ui.frame.mood.color),
        cushion = settings.room && "bed" in Room.shown(ui.needs.level, settings.roomHidden),
    )
    var m = modifier
        .onSizeChanged { sz ->
            val g = BuddyGeometry.layout(sz.width.toFloat(), sz.height.toFloat(), scale)
            range = if (wander) ((sz.width - g.bw * 1.12f) / 2f).coerceAtLeast(0f) else 0f
        }
        .semantics { contentDescription = "${settings.name}, feeling ${ui.frame.mood.id}. Tap to pet, drag across its head to stroke it." }
    if (interactive) {
        fun geo(w: Int, h: Int) = BuddyGeometry.layout(w.toFloat(), h.toFloat(), scale).shifted(posX.value * range)
        m = m.pointerInput(Unit) {
            detectTapGestures(onTap = { pos ->
                val zone = BuddyGeometry.zoneAt(geo(size.width, size.height), pos.x, pos.y)
                if (zone != null) {
                    val a = touchBrain.tap(zone, System.currentTimeMillis(), current.needs.happiness)
                    start(a)
                    if (a in setOf(IdleAnim.BLISS, IdleAnim.CHIN, IdleAnim.FLOP, IdleAnim.EARS_DOWN, IdleAnim.WIGGLE)) petTick += 1
                    graph.engine.pet(zone, a)
                } else if (wander && range > 0f) {
                    graph.engine.touched()
                    val target = ((pos.x - size.width / 2f) / range).coerceIn(-1f, 1f)
                    if (kotlin.math.abs(target - posX.value) > 0.15f) scope.launch { hopTo(target) } // "come here!"
                } else {
                    graph.engine.touched()
                }
            })
        }.pointerInput(Unit) {
            var stroking = false
            var lastMs = 0L
            detectDragGestures(
                onDragStart = { pos ->
                    val zone = BuddyGeometry.zoneAt(geo(size.width, size.height), pos.x, pos.y)
                    stroking = zone == PetZone.HEAD || zone == PetZone.EARS || zone == PetZone.CHEEK
                    lastMs = System.currentTimeMillis()
                    if (!stroking) touchLook = norm(pos, size)
                    graph.engine.touched()
                },
                onDrag = { change, _ ->
                    if (stroking) {
                        val now = System.currentTimeMillis()
                        val a = touchBrain.stroke(now - lastMs)
                        val playing = act
                        if (a == IdleAnim.FLOP) start(IdleAnim.FLOP)
                        else if (playing == null || (playing.anim != IdleAnim.FLOP && playing.progress(now) > 0.6f)) start(IdleAnim.BLISS)
                        graph.engine.stroke(now - lastMs, a)
                        lastMs = now
                    } else {
                        touchLook = norm(change.position, size)
                    }
                },
                onDragEnd = { if (stroking) touchBrain.strokeEnded(); stroking = false; touchLook = null },
                onDragCancel = { if (stroking) touchBrain.strokeEnded(); stroking = false; touchLook = null },
            )
        }
    }
    Buddy(look, m, place = { Placement(posX.value * range, hop.value, dir) })
}

private fun norm(p: Offset, s: IntSize): Offset {
    if (s.width <= 0 || s.height <= 0) return Offset.Zero
    return Offset(
        ((p.x - s.width / 2f) / (s.width / 2f)).coerceIn(-1f, 1f),
        ((p.y - s.height / 2f) / (s.height / 2f)).coerceIn(-1f, 1f),
    )
}

/** Used by screens that only need a small, non-interactive bunny. */
@Composable
fun MiniBuddy(graph: Graph, ui: BuddyUi, modifier: Modifier = Modifier) = BuddyView(graph, ui, modifier, interactive = false)

/** Full-width primary button used on several screens. */
@Composable
fun WideButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(text, textAlign = TextAlign.Center)
    }
}
