package com.king.buddy.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.brain.Brain
import com.king.buddy.core.care.Snacks
import com.king.buddy.core.diary.Badges
import com.king.buddy.core.diary.BuddyLog
import com.king.buddy.core.diary.ChartMath
import com.king.buddy.core.diary.DayView
import com.king.buddy.core.diary.DiaryDates
import com.king.buddy.core.diary.DiaryStats
import com.king.buddy.core.diary.DiaryWriter
import com.king.buddy.core.diary.WeekRecaps
import com.king.buddy.core.habits.Habit
import com.king.buddy.core.engine.Lines
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.core.skins.Skins
import com.king.buddy.engine.BuddyUi
import com.king.buddy.ui.draw.BuddyLook
import com.king.buddy.ui.draw.ChartInk
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val DAY_LONG: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val DAY_SHORT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val DAY_TICK: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val WEEKDAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val MOOD_FACES = listOf("😫", "😕", "😐", "🙂", "😄")

private fun face(v: Float?): String = v?.let { MOOD_FACES[(it.roundToInt() - 1).coerceIn(0, 4)] } ?: "–"
private fun minutes(sec: Int): String = DiaryStats.duration(sec)
/** Axis numbers: "5", or "2.5" when the step isn't whole. */
private fun num(v: Float): String = if (v % 1f == 0f) v.toInt().toString() else "%.1f".format(Locale.US, v)
private fun sessions(v: Float): String = num((v * 10).roundToInt() / 10f).let { "$it session" + if (it == "1") "" else "s" }

/** "+25 min vs 7-day avg"; for today, numbers are still growing, so just "so far today". */
private fun vsWeek(delta: Float?, isToday: Boolean, fmt: (Float) -> String): String? = when {
    isToday -> "so far today"
    delta == null -> null
    abs(delta) < 0.05f -> "same as the 7-day avg"
    else -> (if (delta > 0) "+" else "−") + fmt(abs(delta)) + " vs 7-day avg"
}

/** Diary: Day (a page per day, written by the buddy), Week and Month (trends). */
@Composable
fun DiaryScreen(graph: Graph) {
    val ctx = LocalContext.current
    val version by graph.diary.version.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val brain by graph.brain.state.collectAsState()
    val ui by graph.engine.ui.collectAsState()
    val days = remember(version) { graph.diary.views() }
    val pantry by graph.pantry.state.collectAsState()
    val today = LocalDate.now()
    var range by rememberSaveable { mutableStateOf("day") }
    var card by remember { mutableStateOf(false) }
    var dayText by rememberSaveable { mutableStateOf(today.toString()) }
    val day = LocalDate.parse(dayText).let { if (it.isAfter(today)) today else it }
    LaunchedEffect(Unit) { graph.engine.syncDiaryNow() }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val ok = runCatching {
            ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(DiaryStats.csv(graph.diary.views().values.toList(), brain.groups)) }
        }.isSuccess
        Toast.makeText(ctx, if (ok) "Diary exported 📔" else "Couldn't save the file", Toast.LENGTH_LONG).show()
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // one compact header row: title, the Day / Week / Month switch, and export
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("📔 ${settings.name}'s diary", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f),
                maxLines = 1)
            ChipRow(listOf("day" to "Day", "week" to "Week", "month" to "Month", "year" to "Year", "badges" to "Badges"), range) { range = it }
            if (range == "week") TextButton(onClick = { card = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("📸 Card") }
            TextButton(onClick = { export.launch("pixelbuddy-diary-$today.csv") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("⬇️ CSV") }
        }
        if (days.values.none { it.hasAnything }) {
            Card(Modifier.fillMaxWidth()) {
                Text("Our diary is empty for now 📝", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                Hint("Spend some time together and ${settings.name} writes down what we did: PC time, apps, focus, music, pets… Rate your day below to start your mood trend.")
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (range) {
                "week" -> RangePage(days, today, 7, brain, settings)
                "month" -> RangePage(days, today, 30, brain, settings)
                "year" -> YearPage(days, today) { d -> dayText = d.toString(); range = "day" }
                "badges" -> BadgesPage(Badges.all(days, ui.needs.level, pantry))
                else -> DayPage(graph, days, day, today, brain, settings, ui) { dayText = it.toString() }
            }
        }
    }
    if (card) WeekCardDialog(graph, WeekRecaps.of(days, today), ui) { card = false }
}

// ====================================================================== Day
@Composable
private fun DayPage(
    graph: Graph,
    days: Map<String, DayView>,
    date: LocalDate,
    today: LocalDate,
    brain: Brain,
    settings: BuddySettings,
    ui: BuddyUi,
    onDate: (LocalDate) -> Unit,
) {
    val key = date.toString()
    val view = days[key] ?: DayView(key, null, null)
    val log = view.buddy ?: BuddyLog(key)
    val a = view.activity
    val isToday = date == today
    val groups = brain.groups

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onDate(date.minusDays(1)) }) { Text("◀", fontSize = 18.sp) }
        Text(
            when (date) {
                today -> "Today"
                today.minusDays(1) -> "Yesterday"
                else -> date.format(DAY_LONG)
            },
            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onDate(date.plusDays(1)) }, enabled = !isToday) { Text("▶", fontSize = 18.sp) }
    }

    // The buddy's page, in its own words, with the face it wore most that day.
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            val mood = brain.mood(DiaryStats.topMoods(log, 1).firstOrNull()?.first ?: "loved")
            Buddy(
                BuddyLook(mood = mood, body = Color(Skins.bodyColor(mood.color, ui.species)), species = ui.species, outfit = ui.outfit, scale = 0.9f),
                Modifier.size(84.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(DiaryWriter.entry(view, settings.name, settings.personality, groups, today = isToday), fontSize = 14.sp, color = Ink, lineHeight = 20.sp)
        }
        Text("How was the day for you?", fontSize = 13.sp, color = Ink.copy(alpha = 0.75f))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MOOD_FACES.forEachIndexed { i, f ->
                val n = i + 1
                val on = log.myMood == n
                Box(
                    Modifier
                        .size(44.dp)
                        .background(if (on) Pink.copy(alpha = 0.25f) else Color.Transparent, CircleShape)
                        .clickable { graph.diary.update(key, immediate = true) { it.copy(myMood = if (it.myMood == n) null else n) } }
                        .semantics { contentDescription = "Mood $n of 5" + if (on) ", selected" else "" },
                    contentAlignment = Alignment.Center,
                ) { Text(f, fontSize = if (on) 28.sp else 22.sp) }
            }
        }
        var note by remember(key) { mutableStateOf(log.note) }
        // Older pages load in the background: pick the saved note up if it arrives after we opened.
        LaunchedEffect(key, log.note) { if (note.isEmpty() && log.note.isNotEmpty()) note = log.note }
        OutlinedTextField(
            value = note,
            onValueChange = { t ->
                note = t.take(500)
                graph.diary.update(key, immediate = true) { it.copy(note = note) }
            },
            placeholder = { Text("A line about the day…") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 4,
        )
    }

    fun delta(metric: (DayView) -> Float?) = DiaryStats.deltaVsWeek(days, date, metric)
    TileGrid(
        listOf(
            Triple("⏱ Time at the PC", minutes(a.activeSec), vsWeek(delta(DiaryStats::activeMin), isToday) { minutes((it * 60).roundToInt()) }),
            Triple("🍅 Focus sessions", log.focus.toString(), vsWeek(delta(DiaryStats::focus), isToday) { "%.1f".format(Locale.US, it) }),
            Triple("⌨️ Keys pressed", DiaryStats.compact(a.keys), vsWeek(delta(DiaryStats::keys), isToday) { DiaryStats.compact(it.roundToInt()) }),
            Triple("🎵 Songs", a.songs.toString(), vsWeek(delta(DiaryStats::songs), isToday) { it.roundToInt().toString() }),
        ),
    )
    }
    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {

    if (a.activeSec >= 60) {
        val hourly = DiaryStats.hourly(a).map { it / 60f }
        var sel by remember(key) { mutableStateOf<Int?>(null) }
        val readout = sel?.let { h ->
            val top = DiaryStats.topAppOfHour(a, h)
            "%02d:00–%02d:00 · %s".format(Locale.US, h, (h + 1) % 24, minutes((hourly[h] * 60).roundToInt())) + (top?.let { " · mostly $it" } ?: "")
        } ?: "Tap an hour for details"
        ChartCard("When we were at the PC (minutes per hour)", readout) {
            val peak = hourly.indices.maxByOrNull { hourly[it] }
            ColumnsChart(
                values = hourly, step = ChartMath.minuteStep(hourly.max()), format = { it.roundToInt().toString() },
                xLabels = listOf(0 to "00:00", 6 to "06:00", 12 to "12:00", 18 to "18:00"),
                selected = sel, onSelect = { sel = it },
                description = "Minutes at the PC per hour. Busiest hour: ${peak?.let { "%02d:00".format(Locale.US, it) } ?: "none"}.",
            )
        }

        val cats = DiaryStats.categories(a, groups).filter { it.value > 0 }.toList().sortedByDescending { it.second }
        ChartCard("What we did") {
            RankedBars(
                cats.map { (c, s) -> Ranked(DiaryStats.LABELS.getValue(c), s, ChartInk.Categories[DiaryStats.CATEGORIES.indexOf(c)]) },
                ::minutes, swatches = true,
            )
            Hint("Sorted with your rule groups (Settings › Mood rules), so editing a group re-sorts old days too.")
        }
        ChartCard("Top apps") {
            RankedBars(DiaryStats.topApps(a, 6).map { (n, s) -> Ranked(n, s, if (n == "Other") ChartInk.Other else null) }, ::minutes)
        }
    } else {
        Card(Modifier.fillMaxWidth()) {
            Hint(if (isToday) "No PC time yet today. Connect to your PC and I'll start counting ⏱" else "We didn't spend time at the PC this day.")
        }
    }

    if (log.focusTags.isNotEmpty()) {
        val tags = DiaryStats.chartTags(settings.focusTags, log.focusTags.keys)
        ChartCard("🍅 Focus by tag", "${minutes(log.focusSec)} of focus") {
            RankedBars(
                log.focusTags.entries.sortedByDescending { it.value }.map { (t, sec) ->
                    Ranked(t, sec, tags.indexOf(t).takeIf { it >= 0 }?.let { ChartInk.Categories[it] } ?: ChartInk.Other)
                },
                ::minutes, swatches = true,
            )
        }
    }

    if (a.songs > 0 || a.musicSec > 0) {
        ChartCard("🎵 Music", "${a.songs} songs · ${minutes(a.musicSec)} of music" + if (a.plays > a.songs) " · ${a.plays} plays" else "") {
            if (a.artists.isNotEmpty()) RankedBars(a.artists.take(5).map { Ranked(it.first, it.second) }, { "$it plays" })
            a.topSongs.take(5).forEachIndexed { i, (t, n) ->
                Text("${i + 1}. $t" + if (n > 1) "  ×$n" else "", fontSize = 13.sp, color = Ink, maxLines = 1)
            }
        }
    }

    val moods = DiaryStats.topMoods(log, 6)
    if (moods.isNotEmpty()) {
        ChartCard("How ${settings.name} felt") {
            RankedBars(moods.map { (id, s) -> Ranked("${brain.mood(id).emoji} ${id.replaceFirstChar { it.uppercase() }}", s) }, ::minutes)
        }
    }

    val little = littleThings(view, log)
    if (little.isNotEmpty()) {
        ChartCard("Little things") { little.forEach { Text(it, fontSize = 13.sp, color = Ink) } }
    }

    if (a.activeSec > 0) Hint(
        if (view.fromPc) "PC numbers come from your PC's own all-day diary 💻"
        else "PC numbers are what I saw while we were connected. With PC companion 2.2 the PC keeps an all-day diary too."
    )
    Hint("The diary stays on this phone (and on your PC, for the PC's side). Older pages are kept until you clear the app's data.")
    }
    }
}

private fun littleThings(view: DayView, b: BuddyLog): List<String> {
    val a = view.activity
    fun times(n: Int) = if (n == 1) "once" else "$n times"
    return buildList {
        val play = listOfNotNull(
            b.pets.takeIf { it > 0 }?.let { "🫶 petted ${times(it)}" },
            b.feeds.takeIf { it > 0 }?.let { "🥕 fed ${times(it)}" },
        )
        if (play.isNotEmpty()) add(play.joinToString(" · "))
        if (b.snacks.isNotEmpty()) add("🍽️ " + b.snacks.entries.sortedByDescending { it.value }.joinToString(", ") { (id, n) ->
            (Snacks.byId(id)?.let { "${it.emoji} ${it.name}" } ?: id) + if (n > 1) " ×$n" else ""
        })
        if (b.habits.isNotEmpty()) add(Habit.entries.mapNotNull { h -> b.habits[h.id]?.let { "${h.emoji} ${h.label} $it" } }.joinToString(" · "))
        val joy = listOfNotNull(b.binkies.takeIf { it > 0 }?.let { "🐇 ${it} binky" + if (it > 1) "s" else "" }, b.flops.takeIf { it > 0 }?.let { "🫠 $it flop" + if (it > 1) "s" else "" })
        if (joy.isNotEmpty()) add(joy.joinToString(" · "))
        if (b.focusSec > 0) add("🍅 ${minutes(b.focusSec)} of focus")
        val nudges = listOfNotNull(
            b.nudges["eyes"]?.let { "👀 eye breaks $it" }, b.nudges["water"]?.let { "💧 water reminders $it" },
            b.nudges["posture"]?.let { "🧘 posture $it" },
        )
        if (nudges.isNotEmpty()) add(nudges.joinToString(" · "))
        if (b.pings.isNotEmpty()) add("🔔 " + b.pings.entries.sortedByDescending { it.value }.take(4).joinToString(", ") { "${it.key} ${it.value}" })
        val builds = listOfNotNull(
            (a.hook("build", "pass") + a.hook("build", "fail")).takeIf { it > 0 }?.let { "🛠 builds ${a.hook("build", "pass")} passed, ${a.hook("build", "fail")} failed" },
            (a.hook("test", "pass") + a.hook("test", "fail")).takeIf { it > 0 }?.let { "🧪 tests ${a.hook("test", "pass")} passed, ${a.hook("test", "fail")} failed" },
        )
        if (builds.isNotEmpty()) add(builds.joinToString(" · "))
        if (a.downloads > 0) add("⬇️ ${a.downloads} download${if (a.downloads > 1) "s" else ""}")
        if (b.shakes > 0) add("🌀 shaken ${times(b.shakes)}")
        if (b.sleepSec > 0) add("😴 slept ${minutes(b.sleepSec)} (bedside mode)")
        if (b.xpGained > 0) add("⭐ +${b.xpGained} XP" + (b.level?.let { " · level $it" } ?: ""))
        if (b.weather != null) add("🌦 ${b.weather}" + (b.tempC?.let { ", ${it.roundToInt()}°C" } ?: ""))
        val first = a.first
        val last = a.last
        if (first != null && last != null) add("🕘 first at the PC ${DiaryStats.clock(first)}, last ${DiaryStats.clock(last)}")
    }
}

// ====================================================================== Week / Month
@Composable
private fun RangePage(days: Map<String, DayView>, today: LocalDate, n: Int, brain: Brain, settings: BuddySettings) {
    val dates = DiaryDates.range(today, n)
    val groups = brain.groups
    val xLabels = if (n <= 7) dates.mapIndexed { i, d -> i to d.format(WEEKDAY) }
    else dates.indices.reversed().step(7).map { it to dates[it].format(DAY_TICK) }.reversed()
    fun label(i: Int) = dates[i].let { if (it == today) "Today" else it.format(DAY_SHORT) }
    var showTable by rememberSaveable(n) { mutableStateOf(false) }

    val active = DiaryStats.series(days, dates, DiaryStats::activeMin)
    val focus = DiaryStats.series(days, dates, DiaryStats::focus)
    val mood = DiaryStats.series(days, dates, DiaryStats::myMood)
    val sleep = DiaryStats.series(days, dates, DiaryStats::sleepH)
    val keys = DiaryStats.series(days, dates, DiaryStats::keys)

    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    TileGrid(
        listOf(
            Triple("🔥 Days in a row together", "${DiaryStats.streak(days, today) { it.activity.activeSec >= 30 * 60 }}", "30+ min at the PC"),
            Triple("🍅 Focus streak", "${DiaryStats.streak(days, today) { (it.buddy?.focus ?: 0) > 0 }}", "days with a focus session"),
            Triple("⏱ Average per day", DiaryStats.average(active)?.let { minutes((it * 60).roundToInt()) } ?: "–", "days with a diary page"),
            Triple("😊 Average mood", face(DiaryStats.average(mood)), DiaryStats.average(mood)?.let { "%.1f of 5".format(Locale.US, it) } ?: "rate days on the Day page"),
        ),
    )

    // Time together, stacked by kind. Categories keep their colour on every chart.
    val stacks = DiaryStats.categoryStacks(days, dates, groups).map { m -> DiaryStats.CATEGORIES.map { (m[it] ?: 0) / 60f } }
    val present = DiaryStats.CATEGORIES.indices.filter { c -> stacks.any { it[c] > 0f } }
    if (present.isNotEmpty()) {
        var sel by remember(n) { mutableStateOf<Int?>(null) }
        val readout = sel?.let { i ->
            val parts = present.map { DiaryStats.CATEGORIES[it] to stacks[i][it] }.filter { it.second > 0f }.sortedByDescending { it.second }
                .take(3).joinToString(", ") { "${DiaryStats.LABELS.getValue(it.first)} ${minutes((it.second * 60).roundToInt())}" }
            "${label(i)} · ${minutes((stacks[i].sum() * 60).roundToInt())}" + if (parts.isNotEmpty()) " · $parts" else ""
        } ?: "Tap a day for details"
        val maxMin = stacks.maxOf { it.sum() }
        val step = ChartMath.minuteStep(maxMin)
        ChartCard("Time together, by kind", readout) {
            StackedChart(
                stacks, ChartInk.Categories, step, { if (step >= 60f) "${(it / 60f).roundToInt()}h" else "${it.roundToInt()}m" },
                xLabels, sel, { sel = it },
                description = "Minutes at the PC per day, split by kind of activity, last $n days.",
            )
            Legend(present.map { DiaryStats.LABELS.getValue(DiaryStats.CATEGORIES[it]) to ChartInk.Categories[it] })
        }
    }

    SeriesCard("🍅 Focus sessions", focus.map { it ?: 0f }, xLabels, ::label, n, ::num, wholeSteps = true,
        empty = "No focus sessions yet. Try 🍅 Focus mode on the main screen.", value = ::sessions)

    val byTag = DiaryStats.focusByTag(days, dates)
    if (byTag.isNotEmpty()) {
        val tags = DiaryStats.chartTags(settings.focusTags, byTag.map { it.first })
        val stacks = DiaryStats.tagStacks(days, dates, tags)
        val colors = ChartInk.Categories.take(tags.size) + ChartInk.Other
        val hasOther = stacks.any { it.last() > 0f }
        var sel by remember(n) { mutableStateOf<Int?>(null) }
        val readout = sel?.let { i ->
            val parts = (tags + "Other").mapIndexed { k, t -> t to stacks[i][k] }.filter { it.second > 0f }
            "${label(i)} · " + if (parts.isEmpty()) "no focus" else parts.joinToString(", ") { "${it.first} ${minutes((it.second * 60).roundToInt())}" }
        } ?: byTag.take(3).joinToString(" · ") { "${it.first} ${minutes(it.second)}" }
        val maxMin = stacks.maxOf { it.sum() }
        val step = ChartMath.minuteStep(maxMin)
        ChartCard("🏷️ Focus by tag", readout) {
            StackedChart(
                stacks, colors, step, { if (step >= 60f) "${(it / 60f).roundToInt()}h" else "${it.roundToInt()}m" },
                xLabels, sel, { sel = it },
                description = "Focus minutes per day split by tag, last $n days. Most: ${byTag.first().first}.",
            )
            Legend(tags.mapIndexed { i, t -> t to colors[i] } + if (hasOther) listOf("Other" to ChartInk.Other) else emptyList())
        }
    }

    }
    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (mood.any { it != null }) {
        var sel by remember(n) { mutableStateOf<Int?>(null) }
        val readout = sel?.let { i -> mood[i]?.let { "${label(i)} · ${face(it)} ${it.roundToInt()} of 5" } ?: "${label(i)} · not rated" } ?: "Tap a day for details"
        ChartCard("😊 Your mood", readout) {
            LineChart(
                mood, 0.6f, 5.4f, (1..5).map { it.toFloat() to MOOD_FACES[it - 1] }, xLabels, sel, { sel = it },
                description = "Your own mood rating per day, 1 to 5, last $n days.",
            )
        }
    } else {
        Card(Modifier.fillMaxWidth()) { Hint("😊 Rate your days with the faces on the Day page to see your mood trend here.") }
    }

    if (sleep.any { it != null }) {
        SeriesCard("😴 Sleep (hours, bedside mode)", sleep.map { it ?: 0f }, xLabels, ::label, n, ::num, empty = null) {
            "%.1f h".format(Locale.US, it)
        }
    } else {
        Card(Modifier.fillMaxWidth()) { Hint("😴 Put ${settings.name} in 🌙 Bedside mode at night and I'll count your sleep.") }
    }

    SeriesCard("⌨️ Keys pressed", keys.map { it ?: 0f }, xLabels, ::label, n, { DiaryStats.compact(it.roundToInt()) }, wholeSteps = true, empty = null) {
        "${DiaryStats.compact(it.roundToInt())} keys"
    }

    TextButton(onClick = { showTable = !showTable }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (showTable) "Hide numbers" else "📋 Show numbers") }
    if (showTable) {
        Card(Modifier.fillMaxWidth()) {
            NumbersTable(
                listOf("Day", "PC", "Focus", "Mood", "Sleep", "Keys"),
                dates.indices.reversed().map { i ->
                    listOf(
                        dates[i].format(DAY_SHORT),
                        active[i]?.let { minutes((it * 60).roundToInt()) } ?: "–",
                        focus[i]?.roundToInt()?.toString() ?: "–",
                        mood[i]?.roundToInt()?.toString() ?: "–",
                        sleep[i]?.let { "%.1f".format(Locale.US, it) } ?: "–",
                        keys[i]?.let { DiaryStats.compact(it.roundToInt()) } ?: "–",
                    )
                },
            )
        }
    }
    }
    }
}

/** A single-series column card with a dashed average line, or a hint when there's nothing yet. */
@Composable
private fun SeriesCard(
    title: String,
    values: List<Float>,
    xLabels: List<Pair<Int, String>>,
    label: (Int) -> String,
    n: Int,
    tick: (Float) -> String,
    wholeSteps: Boolean = false,
    empty: String?,
    value: (Float) -> String,
) {
    if (values.all { it <= 0f }) {
        if (empty != null) Card(Modifier.fillMaxWidth()) { Hint(empty) }
        return
    }
    var sel by remember(n, title) { mutableStateOf<Int?>(null) }
    val days = values.filter { it > 0f }
    val avg = days.average().toFloat()
    val readout = sel?.let { "${label(it)} · ${value(values[it])}" } ?: "Dashed line: average ${value(avg)} (days with any)"
    ChartCard(title, readout) {
        ColumnsChart(
            values, ChartMath.niceStep(values.max(), 3).let { if (wholeSteps) kotlin.math.ceil(it).coerceAtLeast(1f) else it }, tick, xLabels, sel, { sel = it },
            description = "$title per day, last $n days. Average ${value(avg)}.", reference = avg,
        )
    }
}
