package com.king.buddy.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.focus.Focus
import com.king.buddy.core.focus.FocusPhase
import com.king.buddy.core.settings.BuddySettings
import kotlinx.coroutines.delay
import java.time.LocalDate

/** The focus timer: what it's for (a tag), a big ring with the time left, and start / pause / skip. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusPanel(graph: Graph) {
    val state by graph.engine.focus.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val version by graph.diary.version.collectAsState()
    val cfg = graph.engine.focusConfig()
    var editing by remember { mutableStateOf(false) }
    val tag = if (state.phase != FocusPhase.IDLE && state.tag.isNotEmpty()) state.tag else settings.focusTag
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.running) {
        while (state.running) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }
    val remaining = Focus.remainingMs(state, now)
    val label = when (state.phase) {
        FocusPhase.IDLE -> "Ready when you are"
        FocusPhase.WORK -> if (state.paused) "Paused" else "Focus"
        FocusPhase.SHORT_BREAK -> "Short break"
        FocusPhase.LONG_BREAK -> "Long break"
    }
    val ringColor = if (state.phase == FocusPhase.WORK) Color(0xFFB4436C) else Color(0xFF52B788)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("What are we focusing on?", fontSize = 13.sp, color = InkMuted, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            settings.focusTags.forEach { t ->
                FilterChip(selected = t == tag, onClick = { graph.engine.setFocusTag(t) }, label = { Text(t) }, modifier = Modifier.heightIn(min = 48.dp))
            }
            AssistChip(onClick = { editing = true }, label = { Text("✏️ Edit") }, modifier = Modifier.heightIn(min = 48.dp))
        }
        Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(170.dp)) {
                val stroke = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                val inset = stroke.width / 2
                val arc = Size(size.width - stroke.width, size.height - stroke.width)
                drawArc(Ink.copy(alpha = 0.1f), -90f, 360f, false, Offset(inset, inset), arc, style = stroke)
                drawArc(ringColor, -90f, 360f * Focus.progress(state, cfg, now), false, Offset(inset, inset), arc, style = stroke)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val mins = if (state.phase == FocusPhase.IDLE) cfg.workMin.toLong() else remaining / 60_000
                val secs = if (state.phase == FocusPhase.IDLE) 0 else (remaining / 1000) % 60
                Text("%02d:%02d".format(mins, secs), fontSize = 36.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(label, fontSize = 13.sp, color = Ink)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                state.phase == FocusPhase.IDLE -> Button(onClick = graph.engine::focusStart) { Text("▶ Start ${cfg.workMin} min") }
                state.paused -> Button(onClick = graph.engine::focusResume) { Text("▶ Resume") }
                else -> FilledTonalButton(onClick = graph.engine::focusPause) { Text("⏸ Pause") }
            }
            if (state.phase != FocusPhase.IDLE) {
                FilledTonalButton(onClick = graph.engine::focusSkip) { Text("⏭ Skip") }
                TextButton(onClick = graph.engine::focusStop) { Text("Stop") }
            }
        }
        Text("Today: ${"🍅".repeat(state.doneToday.coerceAtMost(12))}${if (state.doneToday == 0) "none yet" else ""}",
            fontSize = 13.sp, color = Ink)
        val byTag = remember(version) { graph.diary.log(LocalDate.now().toString()).focusTags.entries.sortedByDescending { it.value } }
        if (byTag.isNotEmpty()) Text(byTag.joinToString("  ·  ") { "${it.key} ${DiaryStats.duration(it.value)}" }, fontSize = 13.sp, color = Ink)
        Hint("The bunny stays quiet while you focus. Stop early after 5+ minutes and those minutes still go in the diary under the tag.")
    }
    if (editing) TagEditor(graph) { editing = false }
}

/** Add and remove focus tags ("📚 Study", "🧠 GRE"…). There's always at least one. */
@Composable
private fun TagEditor(graph: Graph, onDone: () -> Unit) {
    val settings by graph.settings.state.collectAsState()
    var text by remember { mutableStateOf("") }
    fun add() {
        val t = BuddySettings.cleanTag(text) ?: return
        graph.settings.update { s ->
            if (t in s.focusTags || s.focusTags.size >= BuddySettings.MAX_TAGS) s else s.copy(focusTags = s.focusTags + t)
        }
        text = ""
    }
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = { TextButton(onClick = { add(); onDone() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Done") } },
        title = { Text("Focus tags") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                settings.focusTags.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t, fontSize = 15.sp, color = Ink, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                graph.settings.update { s ->
                                    val left = s.focusTags - t
                                    if (left.isEmpty()) s else s.copy(focusTags = left, focusTag = if (s.focusTag == t) left.first() else s.focusTag)
                                }
                            },
                            enabled = settings.focusTags.size > 1,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Remove") }
                    }
                }
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(40) }, singleLine = true,
                    label = { Text("New tag, e.g. 🧠 GRE") }, modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { TextButton(onClick = { add() }, enabled = text.isNotBlank()) { Text("Add") } },
                )
                Hint("Emoji first looks nice in the diary charts. Up to ${BuddySettings.MAX_TAGS} tags. Old tags stay in the diary.")
            }
        },
    )
}
