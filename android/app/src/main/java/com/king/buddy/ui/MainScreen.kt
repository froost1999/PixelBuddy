package com.king.buddy.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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
import com.king.buddy.core.idle.IdleDirector
import com.king.buddy.core.idle.IdlePlay
import com.king.buddy.core.needs.NeedsMath
import com.king.buddy.core.settings.Mode
import com.king.buddy.engine.BuddyUi
import com.king.buddy.net.Link
import com.king.buddy.ui.draw.BuddyLook
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.roundToInt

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

/**
 * The bunny's stage: the bunny on the left at full height, and a column on the right with
 * its name, the connection, what it's saying, and its needs. The background takes on the
 * colour of the mood.
 */
@Composable
private fun Stage(graph: Graph, ui: BuddyUi, modifier: Modifier) {
    val settings by graph.settings.state.collectAsState()
    val moodColor by animateColorAsState(Color(ui.frame.mood.color), tween(700), label = "mood")
    Surface(modifier, shape = RoundedCornerShape(28.dp), color = Color.White, shadowElevation = 1.dp) {
        Row(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(moodColor.copy(alpha = 0.42f), Color(0xFFFFF7F1)))),
        ) {
            BuddyView(graph, ui, Modifier.weight(0.6f).fillMaxHeight(), scale = 1.2f)
            Column(
                Modifier.weight(0.4f).fillMaxHeight().padding(top = Space.m, end = Space.m, bottom = Space.m),
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Pill("🐾 ${settings.name} · Lv ${ui.needs.level}")
                ConnectionPill(ui)
                Spacer(Modifier.weight(1f))
                Bubble(ui.frame.line)
                Spacer(Modifier.weight(1f))
                Needs(graph, ui)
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

/** Energy, tummy and love as three slim meters, with the Feed button. */
@Composable
private fun Needs(graph: Graph, ui: BuddyUi) {
    val n = ui.needs
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White.copy(alpha = 0.85f)) {
        Column(Modifier.padding(Space.m), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Meter("⚡", "Energy", n.energy)
            Meter("🥕", "Tummy", 100f - n.hunger)
            Meter("💖", "Love", n.happiness)
            LinearProgressIndicator(progress = { NeedsMath.levelProgress(n.xp) }, modifier = Modifier.fillMaxWidth().height(3.dp),
                color = Pink, trackColor = Blush)
            FilledTonalButton(onClick = { graph.engine.feed() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("🥕 Feed") }
        }
    }
}

@Composable
private fun Meter(icon: String, label: String, value: Float) {
    val v = value.coerceIn(0f, 100f)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$label ${v.roundToInt()} percent" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 13.sp, modifier = Modifier.width(22.dp))
        LinearProgressIndicator(progress = { v / 100f }, modifier = Modifier.weight(1f).height(6.dp),
            color = if (v < 25f) Pink else Rose, trackColor = Blush)
    }
}

@Composable
private fun HomeSide(graph: Graph, ui: BuddyUi, onDiary: () -> Unit) {
    val version by graph.diary.version.collectAsState()
    val today = remember(version) { graph.diary.view(LocalDate.now().toString()) }
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Today together", Modifier.weight(1f))
            TextButton(onClick = onDiary, modifier = Modifier.heightIn(min = 48.dp)) { Text("Diary →") }
        }
        Text(
            "⏱ ${DiaryStats.duration(today.activity.activeSec)} at the PC  ·  🍅 ${today.buddy?.focus ?: 0} focus  ·  🫶 ${today.buddy?.pets ?: 0} pets",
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
/** Idle behaviours (yawn, stretch, wiggle, doze) chosen while nobody is touching the bunny. */
@Composable
fun rememberIdle(graph: Graph, ui: BuddyUi): IdlePlay? {
    val director = remember { IdleDirector() }
    var play by remember { mutableStateOf<IdlePlay?>(null) }
    val calm = ui.frame.mood.calm && ui.frame.reaction == null
    LaunchedEffect(calm, ui.species.tail) {
        while (true) {
            val every = graph.brain.value.personality(graph.settings.value.personality).idleEverySec
            play = director.update(System.currentTimeMillis(), graph.engine.lastTouchMs, calm, every, ui.species.tail != "none")
            delay(250)
        }
    }
    return play
}

/** The interactive bunny: tap to pet (head, ears, cheeks, tummy), drag to make it look at your finger. */
@Composable
fun BuddyView(
    graph: Graph,
    ui: BuddyUi,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    scale: Float = 1f,
) {
    val settings by graph.settings.state.collectAsState()
    val cursor by graph.client.cursor.collectAsState()
    val tilt by graph.sensors.tilt.collectAsState()
    val audio by graph.client.audio.collectAsState()
    var touchLook by remember { mutableStateOf<Offset?>(null) }
    var petTick by remember { mutableIntStateOf(0) }
    val idle = rememberIdle(graph, ui)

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
        idle = idle,
        scale = scale,
        aura = Color(ui.frame.mood.color),
    )
    var m = modifier.semantics { contentDescription = "${settings.name}, feeling ${ui.frame.mood.id}. Tap to pet." }
    if (interactive) {
        m = m.pointerInput(Unit) {
            detectTapGestures(onTap = { pos ->
                val geo = BuddyGeometry.layout(size.width.toFloat(), size.height.toFloat(), scale)
                val zone = BuddyGeometry.zoneAt(geo, pos.x, pos.y)
                if (zone != null) {
                    petTick += 1
                    graph.engine.pet(zone)
                } else {
                    graph.engine.touched()
                }
            })
        }.pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { touchLook = norm(it, size); graph.engine.touched() },
                onDrag = { change, _ -> touchLook = norm(change.position, size) },
                onDragEnd = { touchLook = null },
                onDragCancel = { touchLook = null },
            )
        }
    }
    Buddy(look, m)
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
