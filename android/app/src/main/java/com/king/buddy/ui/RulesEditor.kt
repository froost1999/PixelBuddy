package com.king.buddy.ui

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.brain.BrainEditor
import com.king.buddy.core.brain.BrainParser
import com.king.buddy.core.brain.RuleEngine
import com.king.buddy.core.engine.Lines

/**
 * Edit which apps count as coding/gaming/etc. (chips), or the whole rules file as JSON.
 * Saving takes effect right away; nothing needs rebuilding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesEditor(graph: Graph, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val brain by graph.brain.state.collectAsState()
    val ui by graph.engine.ui.collectAsState()
    var raw by remember { mutableStateOf(BrainEditor.pretty(brain.raw)) }
    var problems by remember { mutableStateOf<List<String>>(emptyList()) }
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Back") }
            Text("Mood rules", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
        if (ui.online) {
            val app = ui.pc.app
            val groups = brain.groups.filter { (_, kws) -> RuleEngine.appMatches(app, kws) }.keys
            Hint("In front on your PC: ${Lines.friendlyApp(app)} (\"${RuleEngine.normalizeApp(app)}\") → " +
                (groups.joinToString().ifEmpty { "no group" }) + " → mood: ${ui.frame.baseMoodId}")
        }

        brain.groups.forEach { (group, keywords) ->
            Card {
                SectionTitle(group.replaceFirstChar { it.uppercase() })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    keywords.forEach { kw ->
                        InputChip(selected = false, onClick = {
                            graph.brain.save(BrainEditor.pretty(BrainEditor.setGroup(brain.raw, group, keywords - kw)))
                            raw = BrainEditor.pretty(graph.brain.value.raw)
                        }, label = { Text("$kw ✕") })
                    }
                }
                var add by remember(group) { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = add, onValueChange = { add = it.lowercase().trim() }, singleLine = true,
                        label = { Text("Add a process name, e.g. ${if (ui.online) RuleEngine.normalizeApp(ui.pc.app).ifEmpty { "code" } else "code"}") },
                        modifier = Modifier.weight(1f))
                    FilledTonalButton(enabled = add.isNotBlank(), onClick = {
                        graph.brain.save(BrainEditor.pretty(BrainEditor.setGroup(brain.raw, group, keywords + add)))
                        raw = BrainEditor.pretty(graph.brain.value.raw)
                        add = ""
                    }) { Text("Add") }
                }
            }
        }

        Card {
            SectionTitle("Full rules file (JSON)")
            Hint("Moods (colour, eyes, mouth, accessory, motion, lines), the ordered rules that pick them, and reactions. " +
                "First matching rule wins. See README for every option.")
            OutlinedTextField(
                value = raw, onValueChange = { raw = it; problems = emptyList() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 520.dp),
                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
            )
            problems.take(6).forEach { Text("• $it", fontSize = 12.sp, color = Color(0xFFB3261E)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    val p = BrainParser.parse(raw)
                    problems = p.errors + p.warnings
                    toast(if (p.brain != null && p.warnings.isEmpty()) "Looks good ✅" else "${p.errors.size} errors, ${p.warnings.size} warnings")
                }) { Text("Check") }
                Button(onClick = {
                    val p = graph.brain.save(raw)
                    problems = p.errors + p.warnings
                    toast(if (p.brain != null) "Saved ✨" else "Not saved: fix the errors first")
                }) { Text("Save") }
                TextButton(onClick = { graph.brain.reset(); raw = BrainEditor.pretty(graph.brain.value.raw); problems = emptyList() }) {
                    Text("Reset to default")
                }
            }
        }
    }
}
