package com.king.buddy.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.king.buddy.Graph
import com.king.buddy.core.pairing.Pairing
import com.king.buddy.core.pairing.PcProfile
import com.king.buddy.net.FoundPc

/** Pair a PC: scan its QR, pick it from the Wi-Fi list, or type it in. Several PCs can be saved. */
@Composable
fun SetupScreen(graph: Graph, canClose: Boolean, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val pcs by graph.pcs.state.collectAsState()
    val settings by graph.settings.state.collectAsState()
    val found by graph.discovery.found.collectAsState()
    var askCodeFor by remember { mutableStateOf<FoundPc?>(null) }

    DisposableEffect(Unit) {
        graph.discovery.start()
        onDispose { graph.discovery.stop() }
    }

    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    fun scan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        GmsBarcodeScanning.getClient(ctx, options).startScan()
            .addOnSuccessListener { code ->
                val pc = code.rawValue?.let(graph::pairFromUri)
                if (pc != null) {
                    toast("Paired with ${pc.name} 🎉")
                    onDone()
                } else {
                    toast("That QR isn't a Pixel Buddy pairing code")
                }
            }
            .addOnFailureListener { toast("Couldn't open the scanner: ${it.message}") }
    }

    // Two columns in landscape: the quick ways on the left, typing it in and your saved PCs on the right.
    Column(Modifier.fillMaxSize().padding(Space.m), verticalArrangement = Arrangement.spacedBy(Space.m)) {
        ScreenHeader("Find your PC 🐾") {
            TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (pcs.isEmpty()) "Later" else "Done") }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                Card(Modifier.fillMaxWidth()) {
                    SectionTitle("1. Scan the QR")
                    Hint("Run the companion on your PC (python companion.py, or the tray icon › Show pairing QR) and scan the code it shows. " +
                        "This also pins the PC's certificate, so the connection is encrypted and can't be swapped.")
                    Button(onClick = ::scan, modifier = Modifier.heightIn(min = 52.dp)) { Text("📷 Scan QR code") }
                }
                Card(Modifier.fillMaxWidth()) {
                    SectionTitle("2. Or pick it from your Wi-Fi")
                    if (found.isEmpty()) Hint("Looking… (the PC needs 'pip install zeroconf' and the same Wi-Fi)")
                    found.forEach { f ->
                        FilledTonalButton(onClick = { askCodeFor = f }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                            Text("💻 ${f.name}  ·  ${f.host}${if (f.tls) "  🔒" else ""}")
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.m)) {
                Card(Modifier.fillMaxWidth()) { ManualEntry(graph) { toast("Saved ${it.name}"); onDone() } }
                if (pcs.isNotEmpty()) {
                    Card(Modifier.fillMaxWidth()) {
                        SectionTitle("Your PCs")
                        pcs.forEach { pc ->
                            val active = pc.id == (settings.activePcId ?: pcs.first().id)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 56.dp)) {
                                RadioButton(selected = active, onClick = { graph.settings.update { it.copy(activePcId = pc.id) } })
                                Column(Modifier.weight(1f)) {
                                    Text(pc.name, color = Ink)
                                    Hint("${pc.host}:${pc.port} · ${if (pc.tls) if (pc.pin != null) "🔒 pinned" else "🔒 pins on first connect" else "plain ws://"}")
                                }
                                TextButton(onClick = { graph.pcs.remove(pc.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") }
                            }
                        }
                    }
                }
                Hint("Away from home? Install Tailscale on both devices and enter the PC's Tailscale IP (100.x.y.z) or MagicDNS name.")
            }
        }
    }

    askCodeFor?.let { f ->
        var code by remember(f) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askCodeFor = null },
            title = { Text("Pair with ${f.name}") },
            text = {
                Column {
                    Hint("Type the 8-character pairing code your PC shows.")
                    OutlinedTextField(value = code, onValueChange = { code = it.trim() }, singleLine = true, label = { Text("Pairing code") })
                }
            },
            confirmButton = {
                TextButton(enabled = Pairing.validToken(code), onClick = {
                    Pairing.manual(graph.pcs.newId(), f.name, f.host, f.port, code, f.tls)?.let {
                        val saved = graph.savePc(it)
                        toast("Saved ${saved.name}")
                        askCodeFor = null
                        onDone()
                    }
                }) { Text("Connect") }
            },
            dismissButton = { TextButton(onClick = { askCodeFor = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ManualEntry(graph: Graph, onSaved: (PcProfile) -> Unit) {
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf(PcProfile.DEFAULT_PORT.toString()) }
    var token by remember { mutableStateOf("") }
    var secure by remember { mutableStateOf(true) }
    val candidate = Pairing.manual(graph.pcs.newId(), host, host, port.toIntOrNull() ?: -1, token, secure)
    SectionTitle("3. Or type it in")
    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("PC address") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("Pairing code") }, singleLine = true,
            modifier = Modifier.weight(1f))
        OutlinedTextField(value = port, onValueChange = { port = it.filter(Char::isDigit).take(5) }, label = { Text("Port") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.width(96.dp))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Secure (wss://)", color = Ink)
            Hint("Turn off only for the old v1 companion.")
        }
        Switch(checked = secure, onCheckedChange = { secure = it })
    }
    Button(onClick = { candidate?.let { onSaved(graph.savePc(it)) } }, enabled = candidate != null, modifier = Modifier.heightIn(min = 52.dp)) { Text("Connect") }
}
