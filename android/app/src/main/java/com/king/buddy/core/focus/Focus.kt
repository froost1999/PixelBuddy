package com.king.buddy.core.focus

enum class FocusPhase { IDLE, WORK, SHORT_BREAK, LONG_BREAK }

data class FocusConfig(val workMin: Int = 25, val shortMin: Int = 5, val longMin: Int = 15, val longEvery: Int = 4) {
    fun lengthMs(p: FocusPhase): Long = 60_000L * when (p) {
        FocusPhase.WORK -> workMin
        FocusPhase.SHORT_BREAK -> shortMin
        FocusPhase.LONG_BREAK -> longMin
        FocusPhase.IDLE -> 0
    }
}

data class FocusState(
    val phase: FocusPhase = FocusPhase.IDLE,
    val endsAtMs: Long = 0,
    val pausedRemainingMs: Long? = null,
    val cycleDone: Int = 0,   // work sessions in this cycle (long break every N)
    val doneToday: Int = 0,
    val day: String = "",
    val tag: String = "",     // what this focus is for ("📚 Study"), for the diary
) {
    val running get() = phase != FocusPhase.IDLE && pausedRemainingMs == null
    val paused get() = phase != FocusPhase.IDLE && pausedRemainingMs != null
}

enum class FocusEvent { WORK_DONE, BREAK_DONE }

/** A Pomodoro timer as a pure state machine; the UI just calls tick() once a second. */
object Focus {
    private fun rollDay(s: FocusState, day: String) = if (s.day == day) s else s.copy(day = day, doneToday = 0)

    fun start(s: FocusState, cfg: FocusConfig, nowMs: Long, day: String, tag: String = s.tag): FocusState =
        rollDay(s, day).copy(phase = FocusPhase.WORK, endsAtMs = nowMs + cfg.lengthMs(FocusPhase.WORK), pausedRemainingMs = null, tag = tag)

    /** How long the current work session has run so far (0 outside work). Used to log a stopped session's minutes. */
    fun workedMs(s: FocusState, cfg: FocusConfig, nowMs: Long): Long =
        if (s.phase != FocusPhase.WORK) 0 else (cfg.lengthMs(FocusPhase.WORK) - remainingMs(s, nowMs)).coerceIn(0, cfg.lengthMs(FocusPhase.WORK))

    /** A work session cut short still counts its minutes in the diary if it ran at least this long. */
    const val PARTIAL_MIN_MS = 5 * 60_000L

    fun pause(s: FocusState, nowMs: Long): FocusState =
        if (!s.running) s else s.copy(pausedRemainingMs = (s.endsAtMs - nowMs).coerceAtLeast(0))

    fun resume(s: FocusState, nowMs: Long): FocusState =
        if (!s.paused) s else s.copy(endsAtMs = nowMs + (s.pausedRemainingMs ?: 0), pausedRemainingMs = null)

    fun stop(s: FocusState): FocusState = s.copy(phase = FocusPhase.IDLE, pausedRemainingMs = null, endsAtMs = 0)

    fun remainingMs(s: FocusState, nowMs: Long): Long = when {
        s.phase == FocusPhase.IDLE -> 0
        s.pausedRemainingMs != null -> s.pausedRemainingMs
        else -> (s.endsAtMs - nowMs).coerceAtLeast(0)
    }

    fun progress(s: FocusState, cfg: FocusConfig, nowMs: Long): Float {
        val len = cfg.lengthMs(s.phase)
        if (len <= 0) return 0f
        return (1f - remainingMs(s, nowMs).toFloat() / len).coerceIn(0f, 1f)
    }

    private fun afterWork(s: FocusState, cfg: FocusConfig, nowMs: Long, credit: Boolean): FocusState {
        val cycle = if (credit) s.cycleDone + 1 else s.cycleDone
        val long = credit && cycle % cfg.longEvery == 0
        val next = if (long) FocusPhase.LONG_BREAK else FocusPhase.SHORT_BREAK
        return s.copy(
            phase = next, endsAtMs = nowMs + cfg.lengthMs(next), pausedRemainingMs = null,
            cycleDone = if (long) 0 else cycle,
            doneToday = if (credit) s.doneToday + 1 else s.doneToday,
        )
    }

    private fun afterBreak(s: FocusState, cfg: FocusConfig, nowMs: Long): FocusState =
        s.copy(phase = FocusPhase.WORK, endsAtMs = nowMs + cfg.lengthMs(FocusPhase.WORK), pausedRemainingMs = null)

    /** Skipping work never counts as a finished session. */
    fun skip(s: FocusState, cfg: FocusConfig, nowMs: Long): FocusState = when (s.phase) {
        FocusPhase.IDLE -> s
        FocusPhase.WORK -> afterWork(s, cfg, nowMs, credit = false)
        else -> afterBreak(s, cfg, nowMs)
    }

    fun tick(s0: FocusState, cfg: FocusConfig, nowMs: Long, day: String): Pair<FocusState, FocusEvent?> {
        val s = rollDay(s0, day)
        if (!s.running || nowMs < s.endsAtMs) return s to null
        return if (s.phase == FocusPhase.WORK) {
            afterWork(s, cfg, nowMs, credit = true) to FocusEvent.WORK_DONE
        } else {
            afterBreak(s, cfg, nowMs) to FocusEvent.BREAK_DONE
        }
    }
}
