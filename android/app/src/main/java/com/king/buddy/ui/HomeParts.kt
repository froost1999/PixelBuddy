package com.king.buddy.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.care.Snack
import com.king.buddy.core.care.Snacks
import com.king.buddy.core.habits.Habit
import com.king.buddy.core.home.Room
import com.king.buddy.core.needs.NeedsMath
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.engine.BuddyUi
import com.king.buddy.service.HabitNotifier
import com.king.buddy.ui.draw.RoomLook
import com.king.buddy.ui.draw.drawRoom
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToInt

/** The room behind the bunny, gently animated (clouds, rain, twinkling lights) about 25 times a second. */
@Composable
fun RoomBackdrop(ui: BuddyUi, settings: BuddySettings, modifier: Modifier = Modifier) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = System.nanoTime()
        while (true) {
            withFrameNanos { } // waits for the next frame, so it pauses while the app is in the background
            t = (System.nanoTime() - start) / 1e9f
            delay(30)
        }
    }
    val items = remember(ui.needs.level, settings.roomHidden) { Room.shown(ui.needs.level, settings.roomHidden) }
    val wall = Color(Room.wall(settings.wall))
    val weather = ui.weather?.condition
    Canvas(modifier) {
        val now = LocalTime.now()
        drawRoom(RoomLook(wall, now.hour, now.minute, weather, items, ROOM_COL), t)
    }
}

/** Energy, tummy and love, the level bar, and the snack tray (one tap feeds). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareCard(graph: Graph, ui: BuddyUi) {
    val pantry by graph.pantry.state.collectAsState()
    val n = ui.needs
    val level = n.level
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Care", Modifier.weight(1f))
            Text("Lv $level · ${n.xp} XP", fontSize = 13.sp, color = InkMuted)
        }
        Meter("⚡", "Energy", n.energy)
        Meter("🥕", "Tummy", 100f - n.hunger)
        Meter("💖", "Love", n.happiness)
        LinearProgressIndicator(
            progress = { NeedsMath.levelProgress(n.xp) },
            modifier = Modifier.fillMaxWidth().height(4.dp).semantics { contentDescription = "Level progress" },
            color = Pink, trackColor = Blush,
        )
        Text("Snacks", fontSize = 13.sp, color = InkMuted, fontWeight = FontWeight.Medium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Snacks.ALL.forEach { s ->
                SnackTile(s, locked = s.unlock > level, favourite = pantry.favouriteKnown && pantry.favourite == s.id) { graph.engine.feed(s.id) }
            }
        }
        val fav = Snacks.byId(pantry.favourite)
        Hint(
            (if (pantry.favouriteKnown && fav != null) "⭐ Favourite: ${fav.emoji} ${fav.name}. " else "Try different snacks to find its secret favourite 🤫 ") +
                "Hay and greens are everyday food; carrots and fruit are treats (${Snacks.TREATS_PER_DAY} a day).",
        )
    }
}

@Composable
private fun Meter(icon: String, label: String, value: Float) {
    val v = value.coerceIn(0f, 100f)
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$label ${v.roundToInt()} percent" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$icon $label", fontSize = 13.sp, color = Ink, modifier = Modifier.width(84.dp))
        LinearProgressIndicator(progress = { v / 100f }, modifier = Modifier.weight(1f).height(6.dp),
            color = if (v < 25f) Pink else Rose, trackColor = Blush)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnackTile(s: Snack, locked: Boolean, favourite: Boolean, onClick: () -> Unit) {
    val desc = when {
        locked -> "${s.name}, unlocks at level ${s.unlock}"
        else -> "Feed ${s.name}" + (if (s.treat) ", a treat" else "") + (if (favourite) ", its favourite" else "")
    }
    Surface(
        onClick = onClick,
        enabled = !locked,
        shape = RoundedCornerShape(16.dp),
        color = if (favourite) Blush else Color.White,
        border = BorderStroke(1.dp, if (favourite) Pink.copy(alpha = 0.5f) else Blush),
        modifier = Modifier.size(width = 72.dp, height = 74.dp).semantics { contentDescription = desc },
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(4.dp)) {
            Box {
                Text(if (locked) "🔒" else s.emoji, fontSize = 26.sp, color = if (locked) InkMuted else Color.Unspecified)
                if (favourite) Text("⭐", fontSize = 11.sp, modifier = Modifier.align(Alignment.TopEnd))
            }
            Text(
                if (locked) "Lv ${s.unlock}" else s.name.substringBefore(' '),
                fontSize = 11.sp, color = if (locked) InkMuted else Ink, maxLines = 1, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Today's water / stretch / walk, each one tap to log, plus the notification permission if needed. */
@Composable
fun HabitsCard(graph: Graph) {
    val ctx = LocalContext.current
    val settings by graph.settings.state.collectAsState()
    val state by graph.habits.state.collectAsState()
    var asked by remember { mutableIntStateOf(0) } // re-check the permission after the system dialog
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    val cfg = settings.habitsConfig()
    val today = LocalDate.now().toString()
    Card(Modifier.fillMaxWidth()) {
        SectionTitle("Habits today")
        if (!settings.habits) {
            Hint("Habit reminders are off. Turn them on in Settings › Habits.")
            return@Card
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Habit.entries.filter { cfg.plan(it).on }.forEach { h ->
                val count = if (state.day == today) state.count(h) else 0
                val goal = cfg.plan(h).goal
                FilledTonalButton(
                    onClick = { graph.engine.habitDone(h) },
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp).semantics { contentDescription = "${h.label}: $count of $goal today. Tap to log one." },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${h.emoji} $count/$goal", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(progress = { (count.toFloat() / goal).coerceIn(0f, 1f) }, modifier = Modifier.width(52.dp).height(4.dp),
                            color = if (count >= goal) Leafy else Rose, trackColor = Color.White)
                        Text(h.label, fontSize = 11.sp)
                    }
                }
            }
        }
        // (reading "asked" re-checks the permission after the system dialog closes)
        if (asked >= 0 && Build.VERSION.SDK_INT >= 33 && !HabitNotifier.allowed(ctx)) {
            TextButton(onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("🔔 Also remind me when the app is closed")
            }
        } else {
            Hint("Tap one when you've done it. ${settings.name} reminds you between ${cfg.fromHour}:00 and ${cfg.toHour}:00, never while you focus.")
        }
    }
}

/** The reminder on the stage: Done logs it, Later asks again in 15 minutes. */
@Composable
fun HabitBanner(graph: Graph, h: Habit) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color.White, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${h.emoji} ${h.label} time!", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { graph.engine.habitDone(h) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("✓ Done")
                }
                TextButton(onClick = { graph.engine.habitSnooze(h) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Later") }
            }
        }
    }
}
