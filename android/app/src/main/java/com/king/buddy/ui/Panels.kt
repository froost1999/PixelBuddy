package com.king.buddy.ui

import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.protocol.Cmd
import com.king.buddy.engine.BuddyUi
import kotlin.math.roundToInt

@Composable
fun HomeControls(graph: Graph, ui: BuddyUi) {
    val hello by graph.client.hello.collectAsState()
    val on = ui.online
    val send: (String, String?) -> Unit = { n, a -> graph.engine.send(n, a) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("⏮", on) { send(Cmd.PREV, null) }
            BigButton("⏯", on) { send(Cmd.PLAYPAUSE, null) }
            BigButton("⏭", on) { send(Cmd.NEXT, null) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("🔉", on) { send(Cmd.VOL_DOWN, null) }
            BigButton("🔇", on) { send(Cmd.MUTE, null) }
            BigButton("🔊", on) { send(Cmd.VOL_UP, null) }
            BigButton("🔒", on) { send(Cmd.LOCK, null) }
        }
        val launchers = hello?.launch.orEmpty()
        if (launchers.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                launchers.forEach { name ->
                    FilledTonalButton(onClick = { send(Cmd.LAUNCH, name) }, enabled = on) { Text("🚀 $name") }
                }
            }
        }
    }
}

@Composable
fun MeetingPanel(graph: Graph, ui: BuddyUi) {
    val ctx = LocalContext.current
    val nm = remember { ctx.getSystemService(NotificationManager::class.java) }
    var dnd by remember { mutableStateOf(nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) }
    val on = ui.online && "meeting" in ui.caps
    val muted = ui.pc.micMuted
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton(if (muted == true) "🔇\nUnmute" else "🎙️\nMute", on, 110.dp, 84.dp, 18) { graph.engine.send(Cmd.MEETING_MUTE) }
            BigButton("📷\nCamera", on, 110.dp, 84.dp, 18) { graph.engine.send(Cmd.MEETING_CAMERA) }
            BigButton(if (dnd) "🔕\nDND on" else "🔔\nDND off", true, 110.dp, 84.dp, 18) {
                if (!nm.isNotificationPolicyAccessGranted) {
                    openSystemScreen(ctx, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                } else {
                    val ok = runCatching {
                        nm.setInterruptionFilter(
                            if (dnd) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                        )
                    }.isSuccess
                    if (ok) dnd = !dnd
                }
            }
        }
        if ("mic" in ui.caps) {
            FilledTonalButton(onClick = { graph.engine.send(Cmd.MIC_MUTE) }, enabled = ui.online) {
                Text(if (muted == true) "System mic: muted" else "System mic: live")
            }
        }
        Hint("Mute and camera use the hotkeys of the meeting app in front on your PC (Teams, Zoom, Webex, Google Meet). " +
            "With no meeting app in front, Mute toggles the PC's microphone. DND is your phone's Do Not Disturb.")
    }
}

@Composable
fun MacroPanel(graph: Graph, ui: BuddyUi) {
    val layout by graph.client.macros.collectAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val l = layout
        if (!ui.online || l == null) {
            Hint("Bring an app to the front on your PC and its shortcuts show up here.")
            return@Column
        }
        Text("⌨️ ${l.title}", fontWeight = FontWeight.Bold, color = Ink)
        l.buttons.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { b ->
                    FilledTonalButton(onClick = { graph.engine.send(Cmd.MACRO, b.id) }, modifier = Modifier.size(112.dp, 56.dp)) {
                        Text(b.label, fontSize = 13.sp, textAlign = TextAlign.Center, maxLines = 2)
                    }
                }
            }
        }
        Hint("Layouts switch with the app in front. Edit them in companion/config.json on your PC.")
    }
}

@Composable
fun SlidesPanel(graph: Graph, ui: BuddyUi) {
    val on = ui.online && "slides" in ui.caps
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { graph.engine.send(Cmd.SLIDE_PREV) }, enabled = on, modifier = Modifier.size(140.dp, 110.dp)) {
                Text("◀\nPrev", fontSize = 22.sp, textAlign = TextAlign.Center)
            }
            Button(onClick = { graph.engine.send(Cmd.SLIDE_NEXT) }, enabled = on, modifier = Modifier.size(140.dp, 110.dp)) {
                Text("Next\n▶", fontSize = 22.sp, textAlign = TextAlign.Center)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { graph.engine.send(Cmd.SLIDE_START) }, enabled = on) { Text("▶ Start") }
            FilledTonalButton(onClick = { graph.engine.send(Cmd.SLIDE_BLACK) }, enabled = on) { Text("⬛ Black") }
            FilledTonalButton(onClick = { graph.engine.send(Cmd.SLIDE_END) }, enabled = on) { Text("⏹ End") }
        }
        Hint("The phone's volume keys also work: down = next, up = previous.")
    }
}

@Composable
private fun Gauge(label: String, value: Float?, max: Float, unit: String, warnAt: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(110.dp)) {
                val stroke = Stroke(width = size.width * 0.1f, cap = StrokeCap.Round)
                val inset = stroke.width / 2
                val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
                drawArc(Ink.copy(alpha = 0.12f), 150f, 240f, false, Offset(inset, inset), arcSize, style = stroke)
                if (value != null) {
                    val frac = (value / max).coerceIn(0f, 1f)
                    val c = if (value >= warnAt) Color(0xFFE63946) else Color(0xFF52B788)
                    drawArc(c, 150f, 240f * frac, false, Offset(inset, inset), arcSize, style = stroke)
                }
            }
            Text(value?.let { "${it.roundToInt()}$unit" } ?: "—", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
        Text(label, fontSize = 13.sp, color = Ink)
    }
}

@Composable
fun HudPanel(ui: BuddyUi) {
    val t = ui.pc.temps
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Gauge("CPU load", if (ui.online) ui.pc.cpu else null, 100f, "%", 90f)
            Gauge("CPU temp", t?.cpu, 100f, "°", 85f)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Gauge("GPU load", t?.gpuLoad, 100f, "%", 97f)
            Gauge("GPU temp", t?.gpu, 100f, "°", 83f)
        }
        Spacer(Modifier.height(4.dp))
        val extra = listOfNotNull(
            ui.pc.typingCpm.takeIf { it > 0 }?.let { "⌨️ $it keys/min" },
            ui.pc.battery?.let { "🔋 ${it.percent}%${if (it.plugged) " ⚡" else ""}" },
        )
        if (extra.isNotEmpty()) Text(extra.joinToString("   "), fontSize = 13.sp, color = Ink)
        if (t == null || (t.cpu == null && t.gpu == null)) {
            Hint("Temperatures need nvidia-smi (NVIDIA GPUs) or LibreHardwareMonitor's web server on the PC (see README).")
        }
        Spacer(Modifier.padding(2.dp))
    }
}
