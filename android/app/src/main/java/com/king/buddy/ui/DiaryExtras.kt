package com.king.buddy.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.king.buddy.Graph
import com.king.buddy.core.diary.Badge
import com.king.buddy.core.diary.DayView
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.diary.DiaryStats.PixelMetric
import com.king.buddy.core.diary.WeekRecap
import com.king.buddy.core.diary.WeekRecaps
import com.king.buddy.core.skins.Skins
import com.king.buddy.engine.BuddyUi
import com.king.buddy.ui.draw.BuddyAnim
import com.king.buddy.ui.draw.BuddyLook
import com.king.buddy.ui.draw.drawBuddy
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

// ====================================================================== Year in Pixels
/**
 * Your mood: orange (tough) through a neutral grey to blue (great), a diverging scale that
 * stays apart for colour-blind eyes too (checked: every neighbour pair ΔE ≥ 15). Tapping a
 * square names it, so colour is never the only clue.
 */
private val MoodPixels = listOf(Color(0xFFC2410C), Color(0xFFFB923C), Color(0xFFD6D3D1), Color(0xFF4DABF7), Color(0xFF1864AB))
/** Everything else: one rose colour, light to dark. */
private val StepPixels = listOf(Color(0xFFFCC2D7), Color(0xFFF783AC), Color(0xFFE64980), Color(0xFFA61E4D))
private val NoPage = Color(0xFFF1F3F5)   // no diary page (or not rated): a near-white grey
private val Nothing = Color(0xFFDEE2E6)  // a page, but none of this: a light grey, never pink
private val MONTHS = listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")
private val PIXEL_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

private fun pixelColor(metric: PixelMetric, v: Int?): Color = when {
    v == null -> NoPage
    v == 0 -> Nothing
    metric == PixelMetric.MOOD -> MoodPixels[(v - 1).coerceIn(0, 4)]
    else -> StepPixels[(v - 1).coerceIn(0, 3)]
}

/** A year as 12 rows of up to 31 squares, one per day. Tap a square for that day; "Open" jumps to its page. */
@Composable
fun YearPage(days: Map<String, DayView>, today: LocalDate, onOpen: (LocalDate) -> Unit) {
    var year by rememberSaveable { mutableStateOf(today.year) }
    var metricName by rememberSaveable { mutableStateOf(PixelMetric.MOOD.name) }
    val metric = PixelMetric.valueOf(metricName)
    var sel by remember(year) { mutableStateOf<LocalDate?>(null) }
    val filled = remember(days, year, metric) {
        (1..12).sumOf { m -> (1..LocalDate.of(year, m, 1).lengthOfMonth()).count { d -> DiaryStats.pixel(days[LocalDate.of(year, m, d).toString()], metric) != null } }
    }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { year-- }, modifier = Modifier.heightIn(min = 48.dp)) { Text("◀", fontSize = 18.sp) }
                Text("$year", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink)
                TextButton(onClick = { year++ }, enabled = year < today.year, modifier = Modifier.heightIn(min = 48.dp)) { Text("▶", fontSize = 18.sp) }
                Spacer(Modifier.width(8.dp))
                ChipRow(PixelMetric.entries.map { it.name to it.label }, metricName) { metricName = it; sel = null }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Canvas(
                    Modifier
                        .fillMaxSize()
                        .semantics { contentDescription = "Year in pixels for $year, ${metric.label}: $filled days with a colour. Tap a day to see it." }
                        .pointerInput(year) {
                            detectTapGestures { p ->
                                val label = 22.dp.toPx()
                                val cell = minOf((size.width - label) / 31f, size.height / 12f)
                                val m = (p.y / cell).toInt() + 1
                                val d = ((p.x - label) / cell).toInt() + 1
                                if (p.x >= label && m in 1..12 && d in 1..LocalDate.of(year, m, 1).lengthOfMonth()) {
                                    val date = LocalDate.of(year, m, d)
                                    sel = if (date.isAfter(today)) null else date
                                }
                            }
                        },
                ) {
                    val label = 22.dp.toPx()
                    val cell = minOf((size.width - label) / 31f, size.height / 12f)
                    val gap = 2.dp.toPx()
                    val r = CornerRadius(cell * 0.22f, cell * 0.22f)
                    val letters = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = InkMuted.toArgb(); textSize = minOf(cell * 0.6f, 12.sp.toPx()) }
                    for (m in 1..12) {
                        drawContext.canvas.nativeCanvas.drawText(MONTHS[m - 1], 2.dp.toPx(), (m - 1) * cell + cell * 0.7f, letters)
                        val len = LocalDate.of(year, m, 1).lengthOfMonth()
                        for (d in 1..len) {
                            val date = LocalDate.of(year, m, d)
                            if (date.isAfter(today)) continue
                            val tl = Offset(label + (d - 1) * cell + gap / 2, (m - 1) * cell + gap / 2)
                            val sz = Size(cell - gap, cell - gap)
                            drawRoundRect(pixelColor(metric, DiaryStats.pixel(days[date.toString()], metric)), tl, sz, r)
                            if (date == sel) drawRoundRect(Ink, tl, sz, r, style = Stroke(width = 2.dp.toPx()))
                            if (date == today) drawRoundRect(Rose, tl, sz, r, style = Stroke(width = 1.5.dp.toPx()))
                        }
                    }
                }
            }
        }
        Column(Modifier.width(220.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle(metric.label)
                val legend = DiaryStats.pixelLegend(metric)
                legend.forEachIndexed { i, text ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(16.dp).padding(1.dp)) {
                            Canvas(Modifier.fillMaxSize()) { drawRoundRect(pixelColor(metric, i + 1), cornerRadius = CornerRadius(4f, 4f)) }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(text, fontSize = 13.sp, color = Ink)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(16.dp).padding(1.dp)) { Canvas(Modifier.fillMaxSize()) { drawRoundRect(NoPage, cornerRadius = CornerRadius(4f, 4f)) } }
                    Spacer(Modifier.width(8.dp))
                    Text(if (metric == PixelMetric.MOOD) "not rated" else "no page / none", fontSize = 13.sp, color = InkMuted)
                }
                Hint("$filled days this year.")
            }
            Card(Modifier.fillMaxWidth()) {
                val d = sel
                if (d == null) {
                    Hint("Tap a square to see that day.")
                } else {
                    val v = days[d.toString()]
                    Text(d.format(PIXEL_DAY), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                    val b = v?.buddy
                    Text(
                        listOfNotNull(
                            b?.myMood?.let { "Mood ${listOf("😫", "😕", "😐", "🙂", "😄")[(it - 1).coerceIn(0, 4)]} $it of 5" },
                            b?.focusSec?.takeIf { it > 0 }?.let { "🍅 ${DiaryStats.duration(it)} focus" },
                            v?.activity?.activeSec?.takeIf { it > 0 }?.let { "⏱ ${DiaryStats.duration(it)} at the PC" },
                            b?.habits?.values?.sum()?.takeIf { it > 0 }?.let { "💧 $it habits" },
                        ).ifEmpty { listOf("Nothing written that day.") }.joinToString("\n"),
                        fontSize = 13.sp, color = Ink,
                    )
                    FilledTonalButton(onClick = { onOpen(d) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open that day") }
                }
            }
        }
    }
}

// ====================================================================== badges
@Composable
fun BadgesPage(badges: List<Badge>) {
    val earned = badges.count { it.earned }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$earned of ${badges.size} badges ✨", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        LazyVerticalGrid(GridCells.Adaptive(168.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(badges.sortedByDescending { it.earned }, key = { it.id }) { b -> BadgeCard(b) }
        }
    }
}

@Composable
private fun BadgeCard(b: Badge) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (b.earned) Blush else Color.White,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = "${b.name}: ${b.how}. " + if (b.earned) "Earned." else "${b.have.coerceAtMost(b.need)} of ${b.need}."
        },
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.emoji, fontSize = 28.sp, modifier = Modifier.alpha(if (b.earned) 1f else 0.35f))
                Spacer(Modifier.width(8.dp))
                Text(b.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (b.earned) Ink else InkMuted, maxLines = 2)
            }
            Text(b.how, fontSize = 12.sp, color = InkMuted, maxLines = 2)
            if (b.earned) {
                Text("Earned ✨", fontSize = 12.sp, color = Rose, fontWeight = FontWeight.Medium)
            } else {
                LinearProgressIndicator(progress = { b.progress }, modifier = Modifier.fillMaxWidth().height(5.dp), color = Pink, trackColor = Color(0xFFF1E6EB))
                Text("${b.have.coerceAtMost(b.need)} / ${b.need}", fontSize = 12.sp, color = InkMuted)
            }
        }
    }
}

// ====================================================================== the week card
/** Preview of the "our week" image, with Share and Save. */
@Composable
fun WeekCardDialog(graph: Graph, recap: WeekRecap, ui: BuddyUi, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val settings = graph.settings.value
    val bitmap = remember(recap) { RecapImage.render(recap, settings.name, ui, graph.brain.value) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }.getOrNull() == true
        Toast.makeText(ctx, if (ok) "Saved 📸" else "Couldn't save the image", Toast.LENGTH_LONG).show()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(28.dp), color = Cream, modifier = Modifier.padding(24.dp)) {
            Row(Modifier.padding(16.dp).height(340.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Image(
                    bitmap.asImageBitmap(), contentDescription = "Our week card: ${WeekRecaps.headline(recap, settings.name)}",
                    modifier = Modifier.fillMaxHeight().aspectRatio(RecapImage.W / RecapImage.H.toFloat()),
                )
                Column(Modifier.width(200.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Our week 📸", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Hint("A card of the last 7 days to keep or send. Nothing leaves your phone unless you share it.")
                    Spacer(Modifier.weight(1f))
                    Button(onClick = { RecapImage.share(ctx, bitmap, recap.to) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Share") }
                    FilledTonalButton(onClick = { save.launch("pixelbuddy-week-${recap.to}.png") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Save image") }
                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Close") }
                }
            }
        }
    }
}

/** Draws the week card as a 1080×1350 picture (4:5, the shape most chat apps show nicely). */
object RecapImage {
    const val W = 1080
    const val H = 1350
    private val RANGE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
    private val YEAR: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun render(r: WeekRecap, name: String, ui: BuddyUi, brain: com.king.buddy.core.brain.Brain): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 0f, H.toFloat(), 0xFFFFDCE8.toInt(), 0xFFFFF8F3.toInt(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), bg)
        val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        fun text(size: Float, color: Int, b: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = if (b) bold else Typeface.DEFAULT }
        val ink = Ink.toArgb()
        val muted = InkMuted.toArgb()

        c.drawText("Our week", 72f, 120f, text(64f, ink, true))
        c.drawText("${r.from.format(RANGE)} – ${r.to.format(YEAR)}", 72f, 172f, text(34f, muted))

        // the bunny, drawn by the same code as in the app, looking loved
        val mood = brain.mood(if (r.empty) "chill" else "loved")
        val look = BuddyLook(mood = mood, body = Color(Skins.bodyColor(mood.color, ui.species)), species = ui.species, outfit = ui.outfit, aura = Color(mood.color))
        c.save()
        c.translate(W - 420f, 30f)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c), Size(380f, 380f)) {
            drawBuddy(look, BuddyAnim(t = 0.35f))
        }
        c.restore()

        // the headline, wrapped
        val head = StaticLayout.Builder.obtain(WeekRecaps.headline(r, name), 0, WeekRecaps.headline(r, name).length, text(46f, ink, true), W - 144)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(8f, 1f).build()
        c.save(); c.translate(72f, 430f); head.draw(c); c.restore()

        // six tiles
        val tiles = listOf(
            "⏱ Together" to DiaryStats.duration(r.togetherSec),
            "🍅 Focus" to DiaryStats.duration(r.focusSec),
            "🏷️ Top tag" to (r.tags.firstOrNull()?.first ?: "–"),
            "😊 Mood" to (r.avgMood?.let { "%.1f of 5".format(Locale.US, it) } ?: "–"),
            "🫶 Pets" to r.pets.toString(),
            "💧 Water" to (r.habits["water"]?.toString() ?: "0"),
        )
        val tileW = (W - 144f - 2 * 24f) / 3f
        val tileH = 170f
        val top = 430f + head.height + 48f
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt() }
        tiles.forEachIndexed { i, (label, value) ->
            val x = 72f + (i % 3) * (tileW + 24f)
            val y = top + (i / 3) * (tileH + 24f)
            c.drawRoundRect(RectF(x, y, x + tileW, y + tileH), 32f, 32f, card)
            c.drawText(label, x + 28f, y + 56f, text(30f, muted))
            val vp = text(if (value.length > 9) 36f else 46f, ink, true)
            c.drawText(ellipsize(value, vp, tileW - 56f), x + 28f, y + 124f, vp)
        }

        // the week's moods as seven pixels
        val py = top + 2 * (tileH + 24f) + 30f
        c.drawText("Our moods", 72f, py + 34f, text(30f, muted))
        val pix = 92f
        r.moods.forEachIndexed { i, v ->
            val x = 72f + i * (pix + 18f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (v?.let { MoodPixels[(it - 1).coerceIn(0, 4)] } ?: NoPage).toArgb() }
            c.drawRoundRect(RectF(x, py + 56f, x + pix, py + 56f + pix), 22f, 22f, p)
            val day = r.from.plusDays(i.toLong()).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.ENGLISH)
            c.drawText(day, x + pix / 2 - 9f, py + 56f + pix + 40f, text(28f, muted))
        }
        r.topSnack?.let { WeekRecaps.snackLabel(it) }?.let { c.drawText("Snack of the week: $it", 72f, H - 120f, text(32f, ink)) }
        c.drawText("Pixel Buddy 🐰 · $name", 72f, H - 64f, text(30f, muted))
        return bmp
    }

    private fun ellipsize(s: String, p: Paint, max: Float): String {
        if (p.measureText(s) <= max) return s
        var t = s
        while (t.isNotEmpty() && p.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    fun share(ctx: Context, bmp: Bitmap, to: LocalDate) {
        val ok = runCatching {
            val dir = File(ctx.cacheDir, "shared").apply { mkdirs() }
            val f = File(dir, "pixelbuddy-week-$to.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
            val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "Share our week").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (!ok) Toast.makeText(ctx, "Couldn't share the image", Toast.LENGTH_LONG).show()
    }
}
