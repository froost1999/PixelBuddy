package com.king.buddy.data

import android.content.Context
import com.king.buddy.core.brain.Brain
import com.king.buddy.core.brain.BrainParse
import com.king.buddy.core.brain.BrainParser
import com.king.buddy.core.needs.Needs
import com.king.buddy.core.pairing.Pairing
import com.king.buddy.core.pairing.PcProfile
import com.king.buddy.core.settings.BuddySettings
import com.king.buddy.core.skins.SkinPack
import com.king.buddy.core.skins.Skins
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

private const val PREFS = "buddy"

/**
 * Writes to a temp file and renames, so a crash mid-save never leaves half a file.
 * Never throws (a full disk must not crash the app); returns false if the save failed.
 */
internal fun writeAtomic(file: File, text: String): Boolean = try {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(file)) {
        file.writeText(text)
        tmp.delete()
    }
    true
} catch (e: Exception) {
    false
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(BuddySettings.fromJson(prefs.getString("settings", null)))
    val state: StateFlow<BuddySettings> = _state.asStateFlow()
    val value: BuddySettings get() = _state.value

    fun update(change: (BuddySettings) -> BuddySettings) {
        val next = change(_state.value)
        if (next == _state.value) return
        _state.value = next
        prefs.edit().putString("settings", next.toJson()).apply()
    }
}

class PcStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<List<PcProfile>> = _state.asStateFlow()

    private fun load(): List<PcProfile> {
        val saved = Pairing.listFromJson(prefs.getString("pcs", null))
        if (saved.isNotEmpty()) return saved
        // Migrate the single PC saved by the first version of the app (plain ws://).
        val host = prefs.getString("host", null)
        val token = prefs.getString("token", null)
        if (!host.isNullOrBlank() && !token.isNullOrBlank()) {
            Pairing.manual("legacy", host, host, PcProfile.DEFAULT_PORT, token, tls = false)?.let {
                save(listOf(it))
                return listOf(it)
            }
        }
        return emptyList()
    }

    private fun save(list: List<PcProfile>) {
        prefs.edit().putString("pcs", Pairing.listToJson(list)).apply()
    }

    fun newId(): String = UUID.randomUUID().toString().take(8)

    /** Adds the PC, or replaces the saved one with the same host and port (re-pairing). */
    fun upsert(pc: PcProfile): PcProfile {
        val existing = _state.value.firstOrNull { it.id == pc.id || (it.host == pc.host && it.port == pc.port) }
        val stored = if (existing != null) pc.copy(id = existing.id) else pc
        val list = _state.value.filterNot { it.id == stored.id } + stored
        _state.value = list
        save(list)
        return stored
    }

    fun remove(id: String) {
        val list = _state.value.filterNot { it.id == id }
        _state.value = list
        save(list)
    }

    fun setPin(id: String, pin: String) {
        val list = _state.value.map { if (it.id == id && it.pin == null) it.copy(pin = pin) else it }
        if (list != _state.value) {
            _state.value = list
            save(list)
        }
    }
}

/** The mood rules. The user's edited copy lives in files/rules.json; assets hold the default. */
class BrainRepository(private val context: Context) {
    private val userFile = File(context.filesDir, "rules.json")
    private val defaultText: String by lazy { context.assets.open("buddy/rules.json").bufferedReader().use { it.readText() } }
    private val default: Brain by lazy { BrainParser.parse(defaultText).brain ?: error("bundled rules.json is broken") }

    val warnings = MutableStateFlow<List<String>>(emptyList()) // declared first: loadInitial() sets it
    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<Brain> = _state.asStateFlow()
    val value: Brain get() = _state.value

    private fun loadInitial(): Brain {
        if (userFile.exists()) {
            val p = BrainParser.parse(runCatching { userFile.readText() }.getOrDefault(""))
            val b = p.brain
            if (b != null) {
                warnings.value = p.warnings
                return b.withMissingFrom(default) // older edited rules still get this version's new reactions
            }
        }
        return default
    }

    val isCustom: Boolean get() = userFile.exists()
    fun currentText(): String = if (userFile.exists()) runCatching { userFile.readText() }.getOrDefault(defaultText) else defaultText

    /** Saves only if the text parses; returns the parse result either way so the editor can show problems. */
    fun save(text: String): BrainParse {
        val p = BrainParser.parse(text)
        val b = p.brain
        if (b != null) {
            val saved = writeAtomic(userFile, text)
            _state.value = b.withMissingFrom(default)
            warnings.value = p.warnings
            if (!saved) return p.copy(warnings = p.warnings + "Couldn't save the file (phone storage full?), so the change lasts until the app restarts")
        }
        return p
    }

    fun reset() {
        userFile.delete()
        _state.value = default
        warnings.value = emptyList()
    }
}

/** Species and outfits: bundled ones plus any skin files you import into files/skins/. */
class SkinRepository(private val context: Context) {
    private val dir = File(context.filesDir, "skins")
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SkinPack> = _state.asStateFlow()
    val value: SkinPack get() = _state.value

    private fun load(): SkinPack {
        val bundled = Skins.parse(context.assets.open("buddy/skins.json").bufferedReader().use { it.readText() }).first
            ?: SkinPack.EMPTY
        val extra = dir.listFiles().orEmpty().filter { it.name.endsWith(".json") }.sortedBy { it.name }
        return extra.fold(bundled) { acc, f -> Skins.parse(runCatching { f.readText() }.getOrDefault("")).first?.let(acc::merge) ?: acc }
    }

    /** Returns warnings, or null if the file isn't a skin pack. */
    fun import(text: String): List<String>? {
        val (pack, warnings) = Skins.parse(text)
        if (pack == null || (pack.species.isEmpty() && pack.outfits.isEmpty())) return null
        writeAtomic(File(dir, "skin-${System.currentTimeMillis()}.json"), text)
        _state.value = load()
        return warnings
    }
}

class NeedsStore(context: Context, private val io: CoroutineScope) {
    private val file = File(context.filesDir, "needs.json")
    private val _state = MutableStateFlow(Needs.fromJson(runCatching { file.readText() }.getOrNull()))
    val state: StateFlow<Needs> = _state.asStateFlow()
    val value: Needs get() = _state.value
    private var pending: Job? = null

    fun update(change: (Needs) -> Needs): Needs {
        val next = change(_state.value)
        if (next != _state.value) {
            _state.value = next
            pending?.cancel()
            pending = io.launch(Dispatchers.IO) {
                delay(2_000) // batch rapid pets into one write
                writeAtomic(file, _state.value.toJson())
            }
        }
        return next
    }
}

/**
 * A small JSON file holding one value (the pantry, the habit counters…), saved in the
 * background shortly after it changes.
 */
class SmallStore<T>(
    context: Context,
    private val io: CoroutineScope,
    name: String,
    parse: (String?) -> T,
    private val write: (T) -> String,
    private val delayMs: Long = 800,
) {
    private val file = File(context.filesDir, name)
    private val _state = MutableStateFlow(parse(runCatching { file.readText() }.getOrNull()))
    val state: StateFlow<T> = _state.asStateFlow()
    val value: T get() = _state.value
    private var pending: Job? = null

    fun update(change: (T) -> T): T {
        val next = change(_state.value)
        if (next != _state.value) {
            _state.value = next
            pending?.cancel()
            pending = io.launch(Dispatchers.IO) {
                delay(delayMs)
                writeAtomic(file, write(_state.value))
            }
        }
        return next
    }
}
