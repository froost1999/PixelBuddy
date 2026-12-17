package com.king.buddy.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.king.buddy.Graph
import com.king.buddy.core.settings.Names

/**
 * Naming card. [first] = the one-time "Hi! I'm new here" version shown on first launch;
 * otherwise it's the rename card (tap the name badge, or long-press the buddy).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NameDialog(graph: Graph, first: Boolean, onDismiss: () -> Unit) {
    val s by graph.settings.state.collectAsState()
    var name by remember { mutableStateOf(if (first) "" else s.name) }
    var ideas by remember { mutableStateOf(Names.suggestions(exclude = s.name)) }
    val cleaned = Names.clean(name)

    AlertDialog(
        onDismissRequest = {
            if (first) graph.settings.update { it.copy(named = true) }
            onDismiss()
        },
        title = { Text(if (first) "Hi! I'm new here 🥺👉👈" else "A new name? ✏️") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (first) "What would you like to call me?" else "What should I be called?", fontSize = 15.sp, color = Ink)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(Names.MAX + 8) },
                    singleLine = true,
                    placeholder = { Text(ideas.first()) },
                    trailingIcon = { TextButton(onClick = { name = Names.random(exclude = name) }) { Text("🎲", fontSize = 20.sp) } },
                    supportingText = { Text("${name.trim().length.coerceAtMost(Names.MAX)}/${Names.MAX} · emoji are fine 🐾") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ideas.forEach { idea ->
                        FilterChip(selected = idea == name, onClick = { name = idea }, label = { Text(idea) })
                    }
                    TextButton(onClick = { ideas = Names.suggestions(exclude = name) }) { Text("More ✨") }
                }
            }
        },
        confirmButton = {
            Button(enabled = cleaned != null, onClick = {
                cleaned?.let { graph.engine.rename(it) }
                onDismiss()
            }) { Text("That's me! 💕") }
        },
        dismissButton = {
            TextButton(onClick = {
                if (first) graph.settings.update { it.copy(named = true) }
                onDismiss()
            }) { Text(if (first) "Keep \"${s.name}\"" else "Cancel") }
        },
    )
}
