package com.king.buddy.ui

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.geometry.BuddyGeometry
import com.king.buddy.core.idle.IdleDirector
import com.king.buddy.core.idle.IdlePlay
import com.king.buddy.core.needs.NeedsMath
import com.king.buddy.core.settings.Mode
import com.king.buddy.ui.draw.BuddyLook
import com.king.buddy.engine.BuddyUi
import com.king.buddy.core.engine.Lines
import com.king.buddy.net.Link
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun BuddyRoot(graph: Graph, activity: ComponentActivity) {
    val sizeClass = calculateWindowSizeClass(activity)
    val wide = sizeClass.widthSizeClass != WindowWidthSizeClass.Compact
    val pcs by graph.pcs.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val ui by graph.engine.ui.collectAsState()
    val mode by graph.engine.mode.collectAsState()
    var screen by rememberSaveable { mutableStateOf(if (pcs.isEmpty()) "setup" else "main") }

    BackHandler(enabled = screen != "main") { screen = if (screen == "rules") "settings" else "main" }
    BackHandler(enabled = screen == "main" && mode != Mode.HOME) { graph.engine.setMode(Mode.HOME) }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    LaunchedEffect(ui.phone.charging, landscape, settings.autoDesk) {
        graph.engine.dockChanged(docked = ui.phone.charging && landscape, enabled = settings.autoDesk)
    }

    BuddyTheme {
        when (screen) {
            "setup" -> SetupScreen(graph, canClose = pcs.isNotEmpty(), onDone = { screen = "main" })
            "settings" -> SettingsScreen(graph, onBack = { screen = "main" }, onPair = { screen = "setup" }, onRules = { screen = "rules" })
            "rules" -> RulesEditor(graph, onBack = { screen = "settings" })
            "diary" -> DiaryScreen(graph, onBack = { screen = "main" })
            else -> when (mode) {
                Mode.DESK -> DeskScreen(graph, inDream = false, onExit = { graph.engine.setMode(Mode.HOME) })
                Mode.BEDSIDE -> BedsideScreen(graph, onExit = { graph.engine.setMode(Mode.HOME) })
                else -> MainScreen(graph, ui, wide, onSettings = { screen = "settings" }, onDiary = { screen = "diary" })
            }
        }
    }
}

@Composable
private fun MainScreen(graph: Graph, ui: BuddyUi, wide: Boolean, onSettings: () -> Unit, onDiary: () -> Unit) {
    val bg by animateColorAsState(Color(ui.bodyColor), tween(600), label = "bg")
    val settings by graph.settings.state.collectAsState()
    var renaming by remember { mutableStateOf(false) }
    if (!settings.named) NameDialog(graph, first = true, onDismiss = {})
    else if (renaming) NameDialog(graph, first = false, onDismiss = { renaming = false })
    val rename = { renaming = true }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0.55f), Cream)))
            .systemBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            TopBar(ui, onSettings, onDiary)
            ModeChips(ui.mode) { graph.engine.setMode(it) }
            Spacer(Modifier.height(6.dp))
            if (wide) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    BuddyPane(graph, ui, Modifier.weight(1f).fillMaxHeight(), rename)
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center,
                    ) { ModePanel(graph, ui) }
                }
            } else {
                BuddyPane(graph, ui, Modifier.weight(1f).fillMaxWidth(), rename)
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { ModePanel(graph, ui) }
            }
        }
    }
}

@Composable
private fun TopBar(ui: BuddyUi, onSettings: () -> Unit, onDiary: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val dot = when (ui.link) {
            Link.ONLINE -> Color(0xFF4CAF50)
            Link.CONNECTING -> Color(0xFFFFB300)
            Link.OFFLINE -> Color(0xFFB0A8B9)
        }
        Box(Modifier.size(10.dp).background(dot, CircleShape))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                when (ui.link) {
                    Link.ONLINE -> "With ${ui.pcName ?: "your PC"}"
                    Link.CONNECTING -> "Looking for ${ui.pcName ?: "your PC"}…"
                    Link.OFFLINE -> "PC not found"
                },
                fontSize = 13.sp, color = Ink,
            )
            ui.error?.let { Text(it, fontSize = 11.sp, color = Color(0xFFB3261E)) }
        }
        TextButton(onClick = onDiary) { Text("📔", fontSize = 20.sp) }
        TextButton(onClick = onSettings) { Text("⚙️", fontSize = 20.sp) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeChips(current: Mode, onPick: (Mode) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Mode.entries.forEach { m ->
            FilterChip(selected = m == current, onClick = { onPick(m) }, label = { Text("${m.emoji} ${m.label}") })
        }
    }
}

@Composable
private fun ModePanel(graph: Graph, ui: BuddyUi) {
    when (ui.mode) {
        Mode.FOCUS -> FocusPanel(graph)
        Mode.MEETING -> MeetingPanel(graph, ui)
        Mode.MACROS -> MacroPanel(graph, ui)
        Mode.SLIDES -> SlidesPanel(graph, ui)
        Mode.HUD -> HudPanel(ui)
        Mode.GAME -> GamePanel(graph)
        else -> HomeControls(graph, ui)
    }
}

@Composable
fun Bubble(text: String) {
    Crossfade(targetState = text, label = "line") { t ->
        Surface(shape = RoundedCornerShape(20.dp), color = Color.White.copy(alpha = 0.92f), shadowElevation = 2.dp) {
            Text(t, Modifier.padding(horizontal = 18.dp, vertical = 10.dp), fontSize = 16.sp, color = Ink, textAlign = TextAlign.Center)
        }
    }
}

/** Idle behaviours (yawn, stretch, tail-chase, doze) chosen while nobody is touching the buddy. */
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

/** The interactive buddy: tap zones to pet, drag to make it look at your finger. */
@Composable
fun BuddyView(
    graph: Graph,
    ui: BuddyUi,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    scale: Float = 1f,
    onLongPress: (() -> Unit)? = null,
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
    )
    var m = modifier
    if (interactive) {
        m = m.pointerInput(Unit) {
            detectTapGestures(onLongPress = { onLongPress?.invoke() }, onTap = { pos ->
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

private fun norm(p: Offset, s: IntSize): Offset = Offset(
    ((p.x - s.width / 2f) / (s.width / 2f)).coerceIn(-1f, 1f),
    ((p.y - s.height / 2f) / (s.height / 2f)).coerceIn(-1f, 1f),
)

@Composable
private fun BuddyPane(graph: Graph, ui: BuddyUi, modifier: Modifier, onRename: () -> Unit) {
    val settings by graph.settings.state.collectAsState()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        NameBadge(settings.name, ui.needs.level, onRename)
        Spacer(Modifier.height(6.dp))
        Bubble(ui.frame.line)
        BuddyView(graph, ui, Modifier.fillMaxWidth().weight(1f), onLongPress = onRename)
        StatusLine(ui)
        Spacer(Modifier.height(6.dp))
        NeedsBar(graph, ui)
    }
}

/** "🐾 Mochi ✏️ · Lv 3": tap to rename. */
@Composable
private fun NameBadge(name: String, level: Int, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.75f), modifier = Modifier.clickable(onClick = onClick)) {
        Text("🐾 $name ✏️  ·  Lv $level", Modifier.padding(horizontal = 14.dp, vertical = 5.dp), fontSize = 14.sp, color = Ink)
    }
}

@Composable
private fun StatusLine(ui: BuddyUi) {
    val text = if (!ui.online) {
        "Start the companion on your PC"
    } else {
        val base = "💻 ${Lines.friendlyApp(ui.pc.app)} · CPU ${ui.pc.cpu.roundToInt()}%"
        if (ui.pc.nowPlaying != null) "$base\n🎵 ${ui.pc.nowPlaying}" else base
    }
    Text(text, fontSize = 13.sp, color = Ink.copy(alpha = 0.75f), textAlign = TextAlign.Center)
}

@Composable
fun NeedsBar(graph: Graph, ui: BuddyUi) {
    val n = ui.needs
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Lv ${n.level} · ⚡${n.energy.roundToInt()} 🍙${(100 - n.hunger).roundToInt()} 💖${n.happiness.roundToInt()}",
                fontSize = 12.sp, color = Ink)
            LinearProgressIndicator(progress = { NeedsMath.levelProgress(n.xp) }, modifier = Modifier.fillMaxWidth().height(4.dp))
        }
        TextButton(onClick = { graph.engine.feed() }) { Text("🍙 Feed") }
    }
}
