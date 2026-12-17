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
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.king.buddy.core.focus.Focus
import com.king.buddy.core.focus.FocusPhase
import com.king.buddy.core.game.HeartGame
import kotlinx.coroutines.delay

@Composable
fun FocusPanel(graph: Graph) {
    val state by graph.engine.focus.collectAsState()
    val cfg = graph.engine.focusConfig()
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
        Hint("The buddy stays quiet while you focus, and gives you a look if a distraction app is in front on your PC.")
    }
}

private fun heart(cx: Float, cy: Float, s: Float) = Path().apply {
    moveTo(cx, cy + s * 0.9f)
    cubicTo(cx - s * 1.6f, cy - s * 0.2f, cx - s * 0.9f, cy - s * 1.2f, cx, cy - s * 0.4f)
    cubicTo(cx + s * 0.9f, cy - s * 1.2f, cx + s * 1.6f, cy - s * 0.2f, cx, cy + s * 0.9f)
    close()
}

@Composable
fun GamePanel(graph: Graph) {
    val game = remember { HeartGame() }
    var frame by remember { mutableIntStateOf(0) } // bumps every frame so the canvas redraws
    var best by remember { mutableIntStateOf(0) }
    var running by remember { mutableIntStateOf(0) } // a new value starts a new round

    LaunchedEffect(running) {
        if (running == 0) return@LaunchedEffect
        game.start()
        var last = 0L
        while (game.running) {
            withFrameNanos { t ->
                val dt = if (last == 0L) 0f else (t - last) / 1e9f
                last = t
                game.update(dt)
                frame++
            }
        }
        best = maxOf(best, game.score)
        graph.engine.gameOver(game.score)
        frame++
    }

    @Suppress("UNUSED_VARIABLE") val tick = frame // read here so score/time text recompose too
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("💕 ${game.score}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("⏱ ${game.timeLeft.toInt()}s", fontSize = 18.sp, color = Ink)
            Text("Best $best", fontSize = 14.sp, color = Ink)
        }
        Box(
            Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.7f))
                .pointerInput(Unit) {
                    detectTapGestures { p ->
                        if (game.tap(p.x, p.y, size.width.toFloat(), size.height.toFloat()) > 0) {
                            graph.sound.boop()
                            frame++
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxWidth().height(300.dp)) {
                @Suppress("UNUSED_VARIABLE") val f = frame
                for (h in game.hearts) {
                    val c = if (h.golden) Color(0xFFFFC94A) else Color(0xFFFF5C8A)
                    drawPath(heart(h.x * size.width, h.y * size.height, h.size * size.width), c)
                }
            }
            if (!game.running) {
                Button(onClick = { running++ }) { Text(if (game.over) "Play again (${game.score})" else "▶ Catch the hearts!") }
            }
        }
        Hint("Tap the hearts before they fall. Golden ones are worth 3. Points become XP for your buddy.")
    }
}
