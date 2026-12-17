package com.king.buddy.ui

import android.text.format.DateFormat
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.core.weather.WeatherApi
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.random.Random

@Composable
private fun rememberNow(stepMs: Long = 1000): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(stepMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(stepMs - now % stepMs)
        }
    }
    return now
}

/** Sets this window's brightness (0..1), or the system default for null. No-op in the screensaver. */
@Composable
private fun WindowBrightness(level: Float?) {
    val activity = LocalContext.current.findActivity() ?: return
    SideEffect {
        val lp = activity.window.attributes
        lp.screenBrightness = level ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        activity.window.attributes = lp
    }
    DisposableEffect(activity) {
        onDispose {
            val lp = activity.window.attributes
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            activity.window.attributes = lp
        }
    }
}

/** Ambient desk clock: big time, weather, now playing and the buddy. Drifts and dims for OLED. */
@Composable
fun DeskScreen(graph: Graph, inDream: Boolean, onExit: () -> Unit) {
    val ui by graph.engine.ui.collectAsState()
    val ctx = LocalContext.current
    val now = rememberNow()
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var drift by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            drift = Offset(Random.nextInt(-14, 15).toFloat(), Random.nextInt(-14, 15).toFloat())
        }
    }
    val zdt = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val night = zdt.hour >= 22 || zdt.hour < 7
    val dim = inDream || night || now - lastTouch > 120_000
    WindowBrightness(if (dim && !inDream) 0.08f else null)
    val clock = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm")
    val date = DateTimeFormatter.ofPattern("EEEE, d MMMM")

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { lastTouch = System.currentTimeMillis() } },
    ) {
        BoxWithConstraints(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp)
                .offset { IntOffset(drift.x.dp.roundToPx(), drift.y.dp.roundToPx()) }
                .alpha(if (dim) 0.55f else 1f),
        ) {
            val wide = maxWidth > maxHeight
            val info: @Composable () -> Unit = {
                Column {
                    Text(zdt.format(clock), fontSize = if (wide) 96.sp else 72.sp, fontWeight = FontWeight.Light, color = Color.White)
                    Text(zdt.format(date), fontSize = 18.sp, color = Color.White.copy(alpha = 0.7f))
                    Spacer(Modifier.height(12.dp))
                    ui.weather?.let { w ->
                        Text("${WeatherApi.emoji(w.condition, w.isDay)} ${w.tempC.toInt()}°", fontSize = 24.sp, color = Color.White)
                    }
                    ui.pc.nowPlaying?.takeIf { ui.online }?.let {
                        Text("🎵 $it", fontSize = 16.sp, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(ui.frame.line, fontSize = 16.sp, color = Color.White.copy(alpha = 0.8f))
                }
            }
            if (wide) {
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1.2f)) { info() }
                    BuddyView(graph, ui, Modifier.weight(1f).fillMaxSize(), interactive = !inDream, scale = 0.85f)
                }
            } else {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    info()
                    BuddyView(graph, ui, Modifier.fillMaxWidth().weight(1f), interactive = !inDream, scale = 0.85f)
                }
            }
        }
        if (!inDream && !dim) {
            TextButton(onClick = onExit, modifier = Modifier.align(Alignment.TopEnd).systemBarsPadding()) {
                Text("✕", fontSize = 20.sp, color = Color.White)
            }
        }
    }
}

private val NightRed = Color(0xFFB04A4A)

/** Bedside: very dim clock, sleep sounds, and an alarm where the buddy wakes you with a sunrise. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BedsideScreen(graph: Graph, onExit: () -> Unit) {
    val ui by graph.engine.ui.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val ctx = LocalContext.current
    val now = rememberNow()
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var waking by remember { mutableStateOf(false) }
    var firedDay by rememberSaveable { mutableStateOf("") }
    var snoozeUntil by remember { mutableLongStateOf(0L) }
    val showControls = now - lastTouch < 15_000

    DisposableEffect(settings.sleepSound, settings.sleepTimerMin, waking) {
        if (!waking) graph.sleep.start(settings.sleepSound, settings.sleepTimerMin)
        onDispose { graph.sleep.stop() }
    }

    LaunchedEffect(settings.alarmOn, settings.alarmHour, settings.alarmMinute, waking, snoozeUntil) {
        while (!waking && (settings.alarmOn || snoozeUntil > 0)) {
            val t = LocalDateTime.now()
            val alarm = t.toLocalDate().atTime(settings.alarmHour, settings.alarmMinute)
            val today = t.toLocalDate().toString()
            val snoozed = snoozeUntil > 0 && System.currentTimeMillis() >= snoozeUntil
            val due = settings.alarmOn && firedDay != today && !t.isBefore(alarm) && Duration.between(alarm, t).toMinutes() < 30
            if (snoozed || due) {
                firedDay = today
                snoozeUntil = 0
                waking = true
            }
            delay(5_000)
        }
    }

    LaunchedEffect(waking) {
        if (!waking) return@LaunchedEffect
        graph.engine.alarm()
        repeat(120) { // ring for up to 10 minutes
            if (!waking) return@LaunchedEffect
            graph.sound.chime(alarm = true)
            if (settings.haptics) graph.sound.buzz()
            delay(5_000)
        }
        waking = false
    }

    val sunrise by animateFloatAsState(if (waking) 1f else 0f, tween(if (waking) 60_000 else 800), label = "sunrise")
    WindowBrightness(0.02f + 0.98f * sunrise)

    val bg = if (waking) {
        Brush.verticalGradient(listOf(Color(0xFFFFB86B).copy(alpha = sunrise), Color(0xFFFF7EB3).copy(alpha = sunrise), Color.Black))
    } else {
        Brush.verticalGradient(listOf(Color.Black, Color.Black))
    }
    val zdt = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
    val clock = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm")

    Box(
        Modifier.fillMaxSize().background(Color.Black).background(bg)
            .pointerInput(Unit) { detectTapGestures { lastTouch = System.currentTimeMillis() } },
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(zdt.format(clock), fontSize = 64.sp, fontWeight = FontWeight.Light, color = if (waking) Color.White else NightRed)
            if (settings.alarmOn) {
                Text("⏰ %02d:%02d".format(settings.alarmHour, settings.alarmMinute), fontSize = 14.sp,
                    color = (if (waking) Color.White else NightRed).copy(alpha = 0.7f))
            }
            BuddyView(graph, ui, Modifier.fillMaxWidth().weight(1f).alpha(if (waking) 1f else 0.45f), scale = 0.8f)
            if (waking) {
                Text(ui.frame.line, fontSize = 22.sp, color = Color.White)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { waking = false; graph.engine.wokeUp(); onExit() }) { Text("☀️ I'm up") }
                    FilledTonalButton(onClick = { waking = false; snoozeUntil = System.currentTimeMillis() + 5 * 60_000 }) {
                        Text("😴 Snooze 5 min")
                    }
                }
            } else if (showControls) {
                BedsideControls(graph, settings)
                TextButton(onClick = onExit) { Text("Leave bedside mode", color = NightRed) }
            } else {
                Text("Tap for controls", fontSize = 12.sp, color = NightRed.copy(alpha = 0.5f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BedsideControls(graph: Graph, s: BuddySettings) {
    val label = mapOf("rain" to "🌧 Rain", "brown" to "🟤 Brown", "pink" to "🌸 Pink", "off" to "🔇 Off")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BuddySettings.SLEEP_SOUNDS.forEach { snd ->
                FilterChip(selected = s.sleepSound == snd, onClick = { graph.settings.update { it.copy(sleepSound = snd) } },
                    label = { Text(label[snd] ?: snd, color = NightRed) })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(15, 30, 45, 60, 0).forEach { m ->
                FilterChip(selected = s.sleepTimerMin == m, onClick = { graph.settings.update { it.copy(sleepTimerMin = m) } },
                    label = { Text(if (m == 0) "∞" else "$m min", color = NightRed) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Alarm", color = NightRed)
            Switch(checked = s.alarmOn, onCheckedChange = { on -> graph.settings.update { it.copy(alarmOn = on) } })
            Spacer(Modifier.width(8.dp))
            fun shift(min: Int) = graph.settings.update {
                val total = ((it.alarmHour * 60 + it.alarmMinute + min) % 1440 + 1440) % 1440
                it.copy(alarmHour = total / 60, alarmMinute = total % 60)
            }
            TextButton(onClick = { shift(-60) }) { Text("−1h", color = NightRed) }
            TextButton(onClick = { shift(-5) }) { Text("−5", color = NightRed) }
            Text("%02d:%02d".format(s.alarmHour, s.alarmMinute), fontSize = 20.sp, color = NightRed)
            TextButton(onClick = { shift(5) }) { Text("+5", color = NightRed) }
            TextButton(onClick = { shift(60) }) { Text("+1h", color = NightRed) }
        }
        Text("Keep the app open on the charger: the alarm rings from this screen.", fontSize = 11.sp,
            color = NightRed.copy(alpha = 0.6f))
        Box(Modifier.size(1.dp))
    }
}
