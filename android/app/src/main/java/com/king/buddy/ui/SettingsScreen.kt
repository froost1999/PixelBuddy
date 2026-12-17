package com.king.buddy.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.king.buddy.Graph
import com.king.buddy.core.needs.NeedsMath
import com.king.buddy.core.settings.Names
import com.king.buddy.core.skins.Skins
import com.king.buddy.service.BuddyService
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(graph: Graph, onBack: () -> Unit, onPair: () -> Unit, onRules: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by graph.settings.state.collectAsState()
    val needs by graph.needs.state.collectAsState()
    val pack by graph.skins.state.collectAsState()
    val brain by graph.brain.state.collectAsState()
    val ui by graph.engine.ui.collectAsState()
    val level = needs.level
    val today = LocalDate.now()
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        graph.settings.update { it.copy(calendar = ok) }
        if (!ok) toast("Calendar reminders need calendar access")
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        graph.settings.update { it.copy(keepAlive = true) }
        BuddyService.start(ctx)
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
        if (text == null) {
            toast("Couldn't read that file")
            return@rememberLauncherForActivityResult
        }
        val skinWarnings = graph.skins.import(text)
        if (skinWarnings != null) {
            toast("Skins added" + if (skinWarnings.isNotEmpty()) " (${skinWarnings.size} warnings)" else " 🎨")
        } else {
            val p = graph.brain.save(text)
            toast(if (p.brain != null) "Mood rules imported ✨" else "Not a rules or skins file: ${p.errors.firstOrNull()}")
        }
    }
    val exportRules = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val ok = runCatching { ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(graph.brain.currentText()) } }.isSuccess
        toast(if (ok) "Rules exported" else "Couldn't save the file")
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Back") }
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        }

        Card {
            SectionTitle("${ui.frame.mood.emoji} Your buddy")
            var name by remember { mutableStateOf(s.name) }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(Names.MAX + 8); Names.clean(name)?.let { n -> graph.settings.update { st -> st.copy(name = n, named = true) } } },
                label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    TextButton(onClick = { Names.random(exclude = s.name).let { n -> name = n; graph.engine.rename(n) } }) { Text("🎲", fontSize = 20.sp) }
                },
            )
            Text("Personality", color = Ink)
            ChipRow(brain.personalities.values.map { it.id to it.name }, s.personality) { id -> graph.settings.update { it.copy(personality = id) } }
            Text("Species", color = Ink)
            ChipRow(pack.species.map { sp -> sp.id to (if (level >= sp.unlock) sp.name else "🔒 ${sp.name} (Lv ${sp.unlock})") }, s.species) { id ->
                val sp = pack.species.first { it.id == id }
                if (level >= sp.unlock) graph.settings.update { it.copy(species = id) } else toast("Unlocks at level ${sp.unlock}")
            }
            Text("Outfit", color = Ink)
            val outfits = listOf(Skins.AUTO to "✨ Auto (seasonal)", Skins.NONE to "None") +
                pack.outfits.filter { it.season == null || it.season.contains(today.monthValue, today.dayOfMonth) }
                    .map { o -> o.id to (if (Skins.available(o, level, today.monthValue, today.dayOfMonth)) o.name else "🔒 ${o.name} (Lv ${o.unlock})") }
            ChipRow(outfits, s.outfit) { id ->
                val o = pack.outfits.firstOrNull { it.id == id }
                if (o == null || Skins.available(o, level, today.monthValue, today.dayOfMonth)) graph.settings.update { it.copy(outfit = id) }
                else toast("Unlocks at level ${o.unlock}")
            }
        }

        Card {
            SectionTitle("Stats · level $level")
            LinearProgressIndicator(progress = { NeedsMath.levelProgress(needs.xp) }, modifier = Modifier.fillMaxWidth())
            Hint("${needs.xp} XP · next level at ${NeedsMath.xpForLevel(level + 1)} XP. Pets, focus sessions and games give XP.")
            StatBar("⚡ Energy", needs.energy)
            StatBar("🍙 Full", 100f - needs.hunger)
            StatBar("💖 Happy", needs.happiness)
            FilledTonalButton(onClick = { graph.engine.feed() }) { Text("🍙 Feed ${s.name}") }
        }

        Card {
            SectionTitle("PCs")
            val pc = graph.activePc()
            Hint(pc?.let { "Using ${it.name} (${it.host})" } ?: "No PC yet")
            Button(onClick = onPair) { Text("Pair / switch PC") }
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

        Card {
            SectionTitle("Reactions")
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
            ToggleRow("Desk mode when docked", "Charging + landscape switches to the desk clock", s.autoDesk) { v -> graph.settings.update { it.copy(autoDesk = v) } }
            val listenerOn = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
            ToggleRow("Perk up on Discord/WhatsApp pings", if (listenerOn) "Only the app name is used, never the message" else "Needs notification access (tap to grant)",
                s.notifyMirror && listenerOn) { v ->
                if (v && !listenerOn) openSystemScreen(ctx, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                graph.settings.update { it.copy(notifyMirror = v) }
            }
        }

        Card {
            SectionTitle("Wellness")
            ToggleRow("20-20-20 eye breaks", "After 20 active minutes at the PC", s.wellnessEyes) { v -> graph.settings.update { it.copy(wellnessEyes = v) } }
            ToggleRow("Hydration", "Every hour at the PC", s.wellnessWater) { v -> graph.settings.update { it.copy(wellnessWater = v) } }
            ToggleRow("Posture", "Every 45 minutes", s.wellnessPosture) { v -> graph.settings.update { it.copy(wellnessPosture = v) } }
            ToggleRow("Meeting in 5 min", "From your phone calendar (start times only)", s.calendar) { v ->
                if (v && ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
                    calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                } else {
                    graph.settings.update { it.copy(calendar = v) }
                }
            }
            Text("Focus: ${s.focusWork} min work · ${s.focusShort} short · ${s.focusLong} long break", color = Ink, fontSize = 14.sp)
            ChipRow(listOf("25" to "25/5", "50" to "50/10", "15" to "15/3"), s.focusWork.toString()) { id ->
                val (w, b) = when (id) { "50" -> 50 to 10; "15" -> 15 to 3; else -> 25 to 5 }
                graph.settings.update { it.copy(focusWork = w, focusShort = b, focusLong = b * 3) }
            }
        }

        Card {
            SectionTitle("Weather")
            var city by remember { mutableStateOf(s.weatherCity) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = {
                    scope.launch {
                        val place = graph.weather.geocode(city)
                        if (place == null) toast("Couldn't find \"$city\"") else {
                            graph.settings.update { it.copy(weatherCity = place.name, weatherLat = place.lat, weatherLon = place.lon) }
                            toast("Weather for ${place.name} ☀️")
                        }
                    }
                }, enabled = city.isNotBlank()) { Text("Set") }
            }
            Hint(ui.weather?.let { "Now: ${it.tempC.roundToInt()}°, ${it.condition}" } ?: "Rain gives the buddy an umbrella. Uses Open-Meteo, no account needed.")
        }

        Card {
            SectionTitle("Smart mode (opt-in)")
            Hint("Your PC sends a small screenshot to a vision model now and then, and the buddy comments on it. " +
                "Costs a little per call. Password managers and banking/login windows are skipped, the screenshot never comes to the phone, " +
                "and numbers/emails are stripped from comments. It also has to be switched on in the PC tray menu, with ANTHROPIC_API_KEY set.")
            ToggleRow("Comment on my screen", if ("smart" in ui.caps) null else "Your PC doesn't offer this yet", s.smart) { v ->
                graph.settings.update { it.copy(smart = v) }
            }
        }

        Card {
            SectionTitle("Mood rules & skins")
            Hint(if (graph.brain.isCustom) "Using your edited rules." else "Using the built-in rules.")
            val warns by graph.brain.warnings.collectAsState()
            if (warns.isNotEmpty()) Hint("⚠️ ${warns.size} warning(s): ${warns.first()}")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRules) { Text("Edit rules") }
                FilledTonalButton(onClick = { importFile.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("Import file") }
                FilledTonalButton(onClick = { exportRules.launch("pixelbuddy-rules.json") }) { Text("Export rules") }
                TextButton(onClick = { graph.brain.reset(); toast("Back to the built-in rules") }) { Text("Reset") }
            }
            Hint("Imported skin files add species and outfits; imported rules files replace the mood rules. No rebuild needed.")
        }
        Hint("Pixel Buddy 2.0 · the screensaver is under Settings > Display > Screen saver; the widget and Quick Settings tile are in their usual places.")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChipRow(items: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (id, label) -> FilterChip(selected = id == selected, onClick = { onPick(id) }, label = { Text(label) }) }
    }
}

@Composable
private fun StatBar(label: String, value: Float) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 13.sp, color = Ink, modifier = Modifier.padding(end = 4.dp))
        LinearProgressIndicator(progress = { (value / 100f).coerceIn(0f, 1f) }, modifier = Modifier.weight(1f))
        Text("${value.roundToInt()}", fontSize = 13.sp, color = Ink)
    }
}
