package com.king.buddy.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.king.buddy.Graph
import com.king.buddy.core.care.Snacks
import com.king.buddy.core.habits.Habit
import com.king.buddy.core.home.Room
import com.king.buddy.core.needs.NeedsMath
import com.king.buddy.core.settings.Names
import com.king.buddy.core.skins.Skins
import com.king.buddy.service.BuddyService
import com.king.buddy.service.HabitNotifier
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

private enum class Section(val icon: String, val label: String) {
    BUDDY("🐰", "Your bunny"), HOME("🏡", "Room & snacks"), LEVEL("⭐", "Level & needs"), HABITS("💧", "Habits"),
    PCS("💻", "PCs"), REACTIONS("✨", "Reactions"),
    WELLNESS("🌿", "Wellness & focus"), WEATHER("🌦️", "Weather"), SMART("🔍", "Smart mode"), RULES("🧩", "Mood rules & skins"), ABOUT("ℹ️", "About"),
}

/**
 * Settings as list-detail (the canonical layout for a wide window): sections on the left,
 * the chosen one on the right, so nothing is a long scroll.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(graph: Graph, onPair: () -> Unit, onRules: () -> Unit) {
    var section by rememberSaveable { mutableStateOf(Section.BUDDY.name) }
    val current = Section.entries.firstOrNull { it.name == section } ?: Section.BUDDY
    Row(Modifier.fillMaxSize().padding(Space.m), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Column(
            Modifier
                .width(232.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(24.dp))
                .padding(Space.s)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("Settings", Modifier.padding(horizontal = Space.m, vertical = Space.s), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
            Section.entries.forEach { sec ->
                val on = sec == current
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .background(if (on) Blush else Color.Transparent, RoundedCornerShape(16.dp))
                        .selectable(selected = on, role = Role.Tab) { section = sec.name }
                        .padding(horizontal = Space.m),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(sec.icon, fontSize = 18.sp, modifier = Modifier.width(30.dp))
                    Text(sec.label, fontSize = 15.sp, color = Ink, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
            Card(Modifier.fillMaxWidth()) {
                SectionTitle("${current.icon}  ${current.label}")
                when (current) {
                    Section.BUDDY -> BuddySection(graph)
                    Section.HOME -> HomeSection(graph)
                    Section.LEVEL -> LevelSection(graph)
                    Section.HABITS -> HabitsSection(graph)
                    Section.PCS -> PcSection(graph, onPair)
                    Section.REACTIONS -> ReactionsSection(graph)
                    Section.WELLNESS -> WellnessSection(graph)
                    Section.WEATHER -> WeatherSection(graph)
                    Section.SMART -> SmartSection(graph)
                    Section.RULES -> RulesSection(graph, onRules)
                    Section.ABOUT -> AboutSection()
                }
            }
            Spacer(Modifier.heightIn(min = Space.l))
        }
    }
}

private fun toast(ctx: android.content.Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

@Composable
private fun ColumnScope.BuddySection(graph: Graph) {
    val ctx = LocalContext.current
    val s by graph.settings.state.collectAsState()
    val needs by graph.needs.state.collectAsState()
    val pack by graph.skins.state.collectAsState()
    val brain by graph.brain.state.collectAsState()
    val level = needs.level
    val today = LocalDate.now()
    var name by remember { mutableStateOf(s.name) }
    OutlinedTextField(
        value = name,
        onValueChange = { name = it.take(Names.MAX + 8); Names.clean(name)?.let { n -> graph.settings.update { st -> st.copy(name = n, named = true) } } },
        label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("Up to ${Names.MAX} characters · emoji are fine 🐾") },
        trailingIcon = {
            TextButton(onClick = { Names.random(exclude = s.name).let { n -> name = n; graph.engine.rename(n) } }) { Text("🎲", fontSize = 20.sp) }
        },
    )
    Text("Personality", color = Ink, fontWeight = FontWeight.Medium)
    ChipRow(brain.personalities.values.map { it.id to it.name }, s.personality) { id -> graph.settings.update { it.copy(personality = id) } }
    Text("Coat", color = Ink, fontWeight = FontWeight.Medium)
    ChipRow(pack.species.map { sp -> sp.id to (if (level >= sp.unlock) sp.name else "🔒 ${sp.name} · Lv ${sp.unlock}") }, s.species) { id ->
        val sp = pack.species.first { it.id == id }
        if (level >= sp.unlock) graph.settings.update { it.copy(species = id) } else toast(ctx, "Unlocks at level ${sp.unlock}")
    }
    Text("Outfit", color = Ink, fontWeight = FontWeight.Medium)
    val outfits = listOf(Skins.AUTO to "✨ Seasonal", Skins.NONE to "None") +
        pack.outfits.filter { it.season == null || it.season.contains(today.monthValue, today.dayOfMonth) }
            .map { o -> o.id to (if (Skins.available(o, level, today.monthValue, today.dayOfMonth)) o.name else "🔒 ${o.name} · Lv ${o.unlock}") }
    ChipRow(outfits, s.outfit) { id ->
        val o = pack.outfits.firstOrNull { it.id == id }
        if (o == null || Skins.available(o, level, today.monthValue, today.dayOfMonth)) graph.settings.update { it.copy(outfit = id) }
        else toast(ctx, "Unlocks at level ${o.unlock}")
    }
    Hint("New coats and outfits unlock as your bunny levels up. Seasonal hats (Santa, Halloween, New Year) appear on their own.")
}

@Composable
private fun ColumnScope.LevelSection(graph: Graph) {
    val s by graph.settings.state.collectAsState()
    val needs by graph.needs.state.collectAsState()
    val level = needs.level
    Text("Level $level", color = Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    LinearProgressIndicator(progress = { NeedsMath.levelProgress(needs.xp) }, modifier = Modifier.fillMaxWidth(), color = Pink, trackColor = Blush)
    Hint("${needs.xp} XP · next level at ${NeedsMath.xpForLevel(level + 1)} XP. Pets, snacks, habits and focus sessions give XP.")
    StatBar("⚡ Energy", needs.energy)
    StatBar("🥕 Tummy", 100f - needs.hunger)
    StatBar("💖 Love", needs.happiness)
    FilledTonalButton(onClick = { graph.engine.feed("hay") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("🌾 Give ${s.name} some hay") }
    Hint("More snacks are on the home screen. Love drops if ${s.name} is ignored for long, so pet and feed it now and then.")
}

@Composable
private fun ColumnScope.HomeSection(graph: Graph) {
    val s by graph.settings.state.collectAsState()
    val needs by graph.needs.state.collectAsState()
    val pantry by graph.pantry.state.collectAsState()
    val level = needs.level
    ToggleRow("Show the room", "${s.name}'s little room behind it on the home screen, with the real sky in the window", s.room) { v ->
        graph.settings.update { it.copy(room = v) }
    }
    Text("Wallpaper", color = Ink, fontWeight = FontWeight.Medium)
    ChipRow(Room.WALLS.map { (id, v) -> id to v.first }, s.wall) { id -> graph.settings.update { it.copy(wall = id) } }
    Text("Furniture", color = Ink, fontWeight = FontWeight.Medium)
    Room.ITEMS.forEach { item ->
        val unlocked = level >= item.unlock
        ToggleRow(
            "${item.emoji} ${item.name}",
            if (unlocked) null else "Unlocks at level ${item.unlock}",
            unlocked && item.id !in s.roomHidden,
            enabled = unlocked && s.room,
        ) { on -> graph.settings.update { it.copy(roomHidden = if (on) it.roomHidden - item.id else it.roomHidden + item.id) } }
    }
    Text("Snacks", color = Ink, fontWeight = FontWeight.Medium)
    Snacks.ALL.forEach { sn ->
        val fed = pantry.fed[sn.id] ?: 0
        val line = when {
            level < sn.unlock -> "🔒 unlocks at level ${sn.unlock}"
            fed == 0 -> if (sn.treat) "treat · not tried yet" else "everyday food · not tried yet"
            else -> (if (sn.treat) "treat" else "everyday food") + " · eaten $fed×" +
                if (pantry.favouriteKnown && pantry.favourite == sn.id) " · ⭐ favourite" else ""
        }
        Text("${sn.emoji} ${sn.name} · $line", fontSize = 14.sp, color = if (level < sn.unlock) InkMuted else Ink)
    }
    Hint(if (pantry.favouriteKnown) "You found its favourite! It does a binky every time 🥰" else "Its favourite is a secret. It gets extra excited when it eats it, and tells you after a few times.")
}

@Composable
private fun ColumnScope.HabitsSection(graph: Graph) {
    val ctx = LocalContext.current
    val s by graph.settings.state.collectAsState()
    var asked by remember { mutableStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    val cfg = s.habitsConfig()
    ToggleRow("Habit reminders", "${s.name} reminds you to drink water, stretch and take a walk", s.habits) { v -> graph.settings.update { it.copy(habits = v) } }
    val goals = mapOf(Habit.WATER to listOf(6, 8, 10, 12), Habit.STRETCH to listOf(3, 5, 8), Habit.WALK to listOf(2, 3, 5))
    Habit.entries.forEach { h ->
        val p = cfg.plan(h)
        ToggleRow("${h.emoji} ${h.label}", "Every ${every(p.everyMin)} · ${p.goal} a day", s.habitOn[h.id] ?: true, enabled = s.habits) { v ->
            graph.settings.update { it.copy(habitOn = it.habitOn + (h.id to v)) }
        }
        if (s.habits && (s.habitOn[h.id] ?: true)) {
            ChipRow(Habit.EVERY_CHOICES.map { it.toString() to every(it) }, p.everyMin.toString()) { v ->
                graph.settings.update { it.copy(habitEvery = it.habitEvery + (h.id to v.toInt())) }
            }
            ChipRow(goals.getValue(h).map { it.toString() to "$it a day" }, p.goal.toString()) { v ->
                graph.settings.update { it.copy(habitGoal = it.habitGoal + (h.id to v.toInt())) }
            }
        }
    }
    Text("Reminders between", color = Ink, fontWeight = FontWeight.Medium)
    ChipRow(listOf(7, 8, 9, 10).map { it.toString() to "from $it:00" }, s.habitFrom.toString()) { v -> graph.settings.update { it.copy(habitFrom = v.toInt()) } }
    ChipRow(listOf(19, 20, 21, 22, 23).map { it.toString() to "until $it:00" }, s.habitTo.toString()) { v -> graph.settings.update { it.copy(habitTo = v.toInt()) } }
    if (asked >= 0 && Build.VERSION.SDK_INT >= 33 && !HabitNotifier.allowed(ctx)) {
        Button(onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("🔔 Allow reminders when the app is closed")
        }
    }
    Hint("Reminders wait while you focus, in meetings and at bedside. With the app closed they come as a notification with Done and Later buttons (within about 15 minutes of being due).")
}

private fun every(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "%.1f h".format(java.util.Locale.US, min / 60f)
}

@Composable
private fun ColumnScope.PcSection(graph: Graph, onPair: () -> Unit) {
    val ctx = LocalContext.current
    val s by graph.settings.state.collectAsState()
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        graph.settings.update { it.copy(keepAlive = true) }
        BuddyService.start(ctx)
    }
    val pc = graph.activePc()
    Hint(pc?.let { "Using ${it.name} (${it.host})" } ?: "No PC paired yet")
    Button(onClick = onPair, modifier = Modifier.heightIn(min = 48.dp)) { Text("Pair or switch PC") }
    ToggleRow("Stay connected in the background", "Shows a small notification while on", s.keepAlive) { on ->
        if (on) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                graph.settings.update { it.copy(keepAlive = true) }
                BuddyService.start(ctx)
            }
        } else {
            graph.settings.update { it.copy(keepAlive = false) }
            BuddyService.stop(ctx)
        }
    }
}

@Composable
private fun ColumnScope.ReactionsSection(graph: Graph) {
    val ctx = LocalContext.current
    val s by graph.settings.state.collectAsState()
    ToggleRow("Eyes follow your PC mouse", checked = s.eyesFollowCursor) { v -> graph.settings.update { it.copy(eyesFollowCursor = v) } }
    ToggleRow("Eyes slide when you tilt the phone", checked = s.tiltEyes) { v -> graph.settings.update { it.copy(tiltEyes = v) } }
    ToggleRow("Bounce to the music's beat", "Needs pycaw on the PC", s.beatSync) { v -> graph.settings.update { it.copy(beatSync = v) } }
    ToggleRow("Sleep in a dark room", checked = s.lightSensor) { v -> graph.settings.update { it.copy(lightSensor = v) } }
    ToggleRow("Get dizzy when shaken", checked = s.shake) { v -> graph.settings.update { it.copy(shake = v) } }
    ToggleRow("Sounds", checked = s.sounds) { v -> graph.settings.update { it.copy(sounds = v) } }
    ToggleRow("Chirpy voice", "Babbles its lines, Animal Crossing style", s.babble, enabled = s.sounds) { v ->
        graph.settings.update { it.copy(babble = v) }
    }
    ToggleRow("Purrs and haptics", checked = s.haptics) { v -> graph.settings.update { it.copy(haptics = v) } }
    ToggleRow("Desk clock while charging", "Plug in the phone and it becomes a desk clock", s.autoDesk) { v -> graph.settings.update { it.copy(autoDesk = v) } }
    val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
    ToggleRow("Perk up on Discord/WhatsApp pings", if (listenerOn) "Only the app name is used, never the message" else "Needs notification access (tap to grant)",
        s.notifyMirror && listenerOn) { v ->
        if (v && !listenerOn) openSystemScreen(ctx, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        graph.settings.update { it.copy(notifyMirror = v) }
    }
}

@Composable
private fun ColumnScope.WellnessSection(graph: Graph) {
    val ctx = LocalContext.current
    val s by graph.settings.state.collectAsState()
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        graph.settings.update { it.copy(calendar = ok) }
        if (!ok) toast(ctx, "Calendar reminders need calendar access")
    }
    ToggleRow("20-20-20 eye breaks", "After 20 active minutes at the PC", s.wellnessEyes) { v -> graph.settings.update { it.copy(wellnessEyes = v) } }
    ToggleRow("Posture", "Every 45 minutes", s.wellnessPosture) { v -> graph.settings.update { it.copy(wellnessPosture = v) } }
    ToggleRow("Meeting in 5 min", "From your phone calendar (start times only)", s.calendar) { v ->
        if (v && ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            calendarPermission.launch(Manifest.permission.READ_CALENDAR)
        } else {
            graph.settings.update { it.copy(calendar = v) }
        }
    }
    Text("Focus: ${s.focusWork} min work · ${s.focusShort} short · ${s.focusLong} long break", color = Ink, fontSize = 14.sp)
    ChipRow(listOf("25" to "25 / 5", "50" to "50 / 10", "15" to "15 / 3"), s.focusWork.toString()) { id ->
        val (w, b) = when (id) { "50" -> 50 to 10; "15" -> 15 to 3; else -> 25 to 5 }
        graph.settings.update { it.copy(focusWork = w, focusShort = b, focusLong = b * 3) }
    }
    Hint("Water reminders moved to Habits. Focus tags (📚 Study, 💻 Work…) are on the Focus screen.")
}

@Composable
private fun ColumnScope.WeatherSection(graph: Graph) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by graph.settings.state.collectAsState()
    val ui by graph.engine.ui.collectAsState()
    var city by remember { mutableStateOf(s.weatherCity) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = {
            scope.launch {
                val place = graph.weather.geocode(city)
                if (place == null) toast(ctx, "Couldn't find \"$city\"") else {
                    graph.settings.update { it.copy(weatherCity = place.name, weatherLat = place.lat, weatherLon = place.lon) }
                    toast(ctx, "Weather for ${place.name} ☀️")
                }
            }
        }, enabled = city.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Set") }
    }
    Hint(ui.weather?.let { "Now: ${it.tempC.roundToInt()}°, ${it.condition}" } ?: "Rain gives the bunny an umbrella. Uses Open-Meteo, no account needed.")
}

@Composable
private fun ColumnScope.SmartSection(graph: Graph) {
    val s by graph.settings.state.collectAsState()
    val ui by graph.engine.ui.collectAsState()
    Hint("Your PC sends a small screenshot to a vision model now and then, and the bunny comments on it. " +
        "Costs a little per call. Password managers and banking/login windows are skipped, the screenshot never comes to the phone, " +
        "and numbers/emails are stripped from comments. It also has to be switched on in the PC tray menu, with ANTHROPIC_API_KEY set.")
    ToggleRow("Comment on my screen", if ("smart" in ui.caps) null else "Your PC doesn't offer this yet", s.smart) { v ->
        graph.settings.update { it.copy(smart = v) }
    }
}

@Composable
private fun ColumnScope.RulesSection(graph: Graph, onRules: () -> Unit) {
    val ctx = LocalContext.current
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
        if (text == null) {
            toast(ctx, "Couldn't read that file")
            return@rememberLauncherForActivityResult
        }
        val skinWarnings = graph.skins.import(text)
        if (skinWarnings != null) {
            toast(ctx, "Skins added" + if (skinWarnings.isNotEmpty()) " (${skinWarnings.size} warnings)" else " 🎨")
        } else {
            val p = graph.brain.save(text)
            toast(ctx, if (p.brain != null) "Mood rules imported ✨" else "Not a rules or skins file: ${p.errors.firstOrNull()}")
        }
    }
    val exportRules = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(graph.brain.currentText()) } }.isSuccess
        toast(ctx, if (ok) "Rules exported" else "Couldn't save the file")
    }
    Hint(if (graph.brain.isCustom) "Using your edited rules." else "Using the built-in rules.")
    val warns by graph.brain.warnings.collectAsState()
    if (warns.isNotEmpty()) Hint("⚠️ ${warns.size} warning(s): ${warns.first()}")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Button(onClick = onRules, modifier = Modifier.heightIn(min = 48.dp)) { Text("Edit rules") }
        FilledTonalButton(onClick = { importFile.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Import file") }
        FilledTonalButton(onClick = { exportRules.launch("pixelbuddy-rules.json") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Export rules") }
        TextButton(onClick = { graph.brain.reset(); toast(ctx, "Back to the built-in rules") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reset") }
    }
    Hint("Imported skin files add bunny coats and outfits; imported rules files replace the mood rules. No rebuild needed.")
}

@Composable
private fun ColumnScope.AboutSection() {
    Text("Pixel Buddy 2.4", color = Ink, fontWeight = FontWeight.SemiBold)
    Hint("The screensaver is under Android Settings › Display › Screen saver. The home-screen widget and the Quick Settings tile are in their usual places.")
    Hint("Everything stays on your phone and your PC. If the app ever crashes, opening it again shows the report with Copy and Share buttons.")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChipRow(items: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (id, label) ->
            FilterChip(selected = id == selected, onClick = { onPick(id) }, label = { Text(label) }, modifier = Modifier.heightIn(min = 40.dp))
        }
    }
}

@Composable
private fun StatBar(label: String, value: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Text(label, fontSize = 14.sp, color = Ink, modifier = Modifier.width(96.dp))
        LinearProgressIndicator(progress = { (value / 100f).coerceIn(0f, 1f) }, modifier = Modifier.weight(1f), color = Rose, trackColor = Blush)
        Text("${value.roundToInt()}", fontSize = 13.sp, color = Ink, modifier = Modifier.width(32.dp))
    }
}
