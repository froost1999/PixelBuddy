package com.king.buddy.data

import android.content.Context
import com.king.buddy.core.diary.Activity
import com.king.buddy.core.diary.BuddyLog
import com.king.buddy.core.diary.DayView
import com.king.buddy.core.diary.DiaryDates
import com.king.buddy.core.parseObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/**
 * The phone's diary: one small file per day for what the buddy saw (b-YYYY-MM-DD.json)
 * and a cached copy of the PC's own log (pc-YYYY-MM-DD.json), so trends work offline.
 * Everything stays on the phone; the diary screen can export a CSV if you want it elsewhere.
 */
class DiaryStore(context: Context, private val io: CoroutineScope) {
    private val dir = File(context.filesDir, "diary").apply { mkdirs() }
    private val lock = Any()
    private val writeLock = Any()
    private val buddy = HashMap<String, BuddyLog>()
    private val pc = HashMap<String, Activity>()
    private val dirty = HashSet<String>()
    @Volatile private var saveJob: Job? = null
    @Volatile private var lastNotify = 0L

    private val _version = MutableStateFlow(0)
    /** Bumps when the diary changes (live updates at most every 5 s, your own edits at once). */
    val version: StateFlow<Int> = _version.asStateFlow()

    init {
        // Today first and right away, so the recorder never starts a fresh page over a saved one.
        val today = LocalDate.now().toString()
        readBuddy(File(dir, "b-$today.json"))?.let { buddy[today] = it }
        io.launch(Dispatchers.IO) {
            val files = dir.listFiles().orEmpty().filter { it.name.endsWith(".json") }
            val b = files.filter { it.name.startsWith("b-") }.mapNotNull(::readBuddy)
            val p = files.filter { it.name.startsWith("pc-") }.mapNotNull { f ->
                val date = f.name.removePrefix("pc-").removeSuffix(".json")
                if (!DiaryDates.valid(date)) null
                else runCatching { parseObject(f.readText()) }.getOrNull()?.let { date to Activity.fromJson(it) }
            }
            synchronized(lock) {
                b.forEach { log -> if (log.date !in buddy) buddy[log.date] = log }
                p.forEach { (d, a) -> if (d !in pc) pc[d] = a }
            }
            _version.value++
        }
    }

    private fun readBuddy(f: File): BuddyLog? =
        if (!f.isFile) null else runCatching { BuddyLog.fromJson(f.readText()) }.getOrNull()?.takeIf { DiaryDates.valid(it.date) }

    fun log(date: String): BuddyLog = synchronized(lock) { buddy[date] } ?: BuddyLog(date)

    /** Change one day's page. [immediate] = your own edit (mood, note): show and save it right away. */
    fun update(date: String, immediate: Boolean = false, change: (BuddyLog) -> BuddyLog) {
        val changed = synchronized(lock) {
            val old = buddy[date] ?: BuddyLog(date)
            val new = change(old)
            if (new != old) {
                buddy[date] = new
                dirty += date
                true
            } else false
        }
        if (!changed) return
        val now = System.currentTimeMillis()
        if (immediate || now - lastNotify > 5_000) {
            lastNotify = now
            _version.value++
        }
        scheduleSave(if (immediate) 1_000 else 30_000)
    }

    /** The PC's own summaries (newer data replaces the cached copy for that date). */
    fun putPc(days: List<Pair<String, Activity>>) {
        if (days.isEmpty()) return
        synchronized(lock) { days.forEach { (d, a) -> pc[d] = a } }
        _version.value++
        io.launch(Dispatchers.IO) {
            synchronized(writeLock) { days.forEach { (d, a) -> writeAtomic(File(dir, "pc-$d.json"), a.toJson().toString()) } }
        }
    }

    fun view(date: String): DayView = synchronized(lock) { DayView(date, pc[date], buddy[date]) }

    fun views(): Map<String, DayView> = synchronized(lock) {
        (buddy.keys + pc.keys).associateWith { DayView(it, pc[it], buddy[it]) }
    }

    private fun scheduleSave(delayMs: Long) {
        val running = saveJob
        if (running?.isActive == true && delayMs >= 30_000) return // a save is already on its way
        running?.cancel()
        saveJob = io.launch(Dispatchers.IO) {
            delay(delayMs)
            flushNow()
        }
    }

    /** Writes pending days now (called when the buddy goes off screen). */
    fun flush() {
        io.launch(Dispatchers.IO) { flushNow() }
    }

    private fun flushNow() = synchronized(writeLock) {
        val todo = synchronized(lock) { dirty.toList().also { dirty.clear() }.mapNotNull { buddy[it] } }
        todo.forEach { runCatching { writeAtomic(File(dir, "b-${it.date}.json"), it.toJson()) } }
    }
}
