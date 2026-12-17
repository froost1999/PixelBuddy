package com.king.buddy.core

import com.king.buddy.core.audio.NoiseSource
import com.king.buddy.core.audio.Tones
import com.king.buddy.core.focus.Focus
import com.king.buddy.core.focus.FocusConfig
import com.king.buddy.core.focus.FocusEvent
import com.king.buddy.core.focus.FocusPhase
import com.king.buddy.core.focus.FocusState
import com.king.buddy.core.game.HeartGame
import com.king.buddy.core.geometry.BuddyGeometry
import com.king.buddy.core.geometry.PetZone
import com.king.buddy.core.idle.IdleAnim
import com.king.buddy.core.idle.IdleDirector
import com.king.buddy.core.sense.FaceDownDetector
import com.king.buddy.core.sense.Hysteresis
import com.king.buddy.core.sense.ShakeDetector
import com.king.buddy.core.sense.Tilt
import com.king.buddy.core.weather.WeatherApi
import com.king.buddy.core.wellness.Wellness
import com.king.buddy.core.wellness.WellnessConfig
import com.king.buddy.core.wellness.WellnessState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class BehaviourTest {
    private val min = 60_000L

    // ------------------------------------------------------------ focus
    @Test
    fun pomodoroCycle() {
        val cfg = FocusConfig(workMin = 25, shortMin = 5, longMin = 15, longEvery = 2)
        var s = Focus.start(FocusState(), cfg, 0, "d1")
        assertEquals(FocusPhase.WORK, s.phase)
        var (n, e) = Focus.tick(s, cfg, 24 * min, "d1")
        assertNull(e)
        Focus.tick(n, cfg, 25 * min, "d1").let { n = it.first; e = it.second }
        assertEquals(FocusEvent.WORK_DONE, e)
        assertEquals(FocusPhase.SHORT_BREAK, n.phase)
        assertEquals(1, n.doneToday)
        Focus.tick(n, cfg, 30 * min, "d1").let { n = it.first; e = it.second }
        assertEquals(FocusEvent.BREAK_DONE, e)
        assertEquals(FocusPhase.WORK, n.phase)
        n = Focus.tick(n, cfg, 55 * min, "d1").first
        assertEquals(FocusPhase.LONG_BREAK, n.phase) // 2nd session -> long break
        assertEquals(0, n.cycleDone)
        s = Focus.tick(n, cfg, 70 * min, "d2").first
        assertEquals(0, s.doneToday) // new day
    }

    @Test
    fun pauseResumeSkip() {
        val cfg = FocusConfig()
        val s = Focus.start(FocusState(), cfg, 0, "d")
        val paused = Focus.pause(s, 10 * min)
        assertEquals(15 * min, Focus.remainingMs(paused, 999 * min))
        assertNull(Focus.tick(paused, cfg, 999 * min, "d").second)
        val resumed = Focus.resume(paused, 100 * min)
        assertEquals(115 * min, resumed.endsAtMs)
        assertEquals(0.4f, Focus.progress(resumed, cfg, 100 * min), 0.001f)
        val skipped = Focus.skip(resumed, cfg, 101 * min)
        assertEquals(FocusPhase.SHORT_BREAK, skipped.phase)
        assertEquals(0, skipped.doneToday) // skipping work earns nothing
        assertEquals(FocusPhase.IDLE, Focus.stop(skipped).phase)
    }

    // ------------------------------------------------------------ wellness
    @Test
    fun twentyTwentyTwentyOnlyCountsActiveTime() {
        val cfg = WellnessConfig(eyes = true, water = false, posture = false)
        var s = WellnessState(lastMs = 1)
        val nudges = mutableListOf<String>()
        var t = 1L
        repeat(25 * 60) { // 25 min, 1 s steps, first 10 min idle
            t += 1000
            val r = Wellness.tick(s, cfg, t, active = it >= 10 * 60)
            s = r.first
            r.second?.let(nudges::add)
        }
        assertEquals(emptyList<String>(), nudges) // only 15 active minutes
        repeat(5 * 60) {
            t += 1000
            Wellness.tick(s, cfg, t, true).let { r -> s = r.first; r.second?.let(nudges::add) }
        }
        assertEquals(listOf("eyes"), nudges)
    }

    @Test
    fun halfSecondTicksStillAddUp() { // the engine ticks every 500 ms
        val cfg = WellnessConfig(eyes = true, water = false, posture = false, eyesMin = 1)
        var s = WellnessState(lastMs = 1)
        var nudge: String? = null
        for (i in 1..130) {
            val r = Wellness.tick(s, cfg, 1 + i * 500L, active = true)
            s = r.first
            if (r.second != null) nudge = r.second
        }
        assertEquals("eyes", nudge) // 65 s of activity > 1 min
    }

    @Test
    fun restingFiveMinutesResetsEyes() {
        val cfg = WellnessConfig()
        val busy = WellnessState(eyesSec = 19 * 60, lastMs = 1)
        val rested = (1..6).fold(busy) { acc, i -> Wellness.tick(acc, cfg, 1 + i * min, active = false).first }
        assertEquals(0L, rested.eyesSec)
        assertEquals(0L, WellnessState().let { Wellness.tick(it, cfg, 5, true) }.first.eyesSec)
    }

    // ------------------------------------------------------------ game
    @Test
    fun catchTheHearts() {
        val g = HeartGame(Random(7), durationSec = 5f)
        g.start()
        repeat(40) { g.update(0.05f) }
        val h = g.hearts.first()
        assertEquals(0, g.tap(5f, 5f, 400f, 800f))
        val pts = g.tap(h.x * 400f, h.y * 800f, 400f, 800f)
        assertTrue(pts >= 1)
        assertEquals(pts, g.score)
        repeat(200) { g.update(0.05f) }
        assertTrue(g.over)
        assertEquals(0, g.tap(1f, 1f, 400f, 800f))
        assertTrue(g.missed > 0)
    }

    // ------------------------------------------------------------ idle
    @Test
    fun idleAnimationsOnlyWhenCalmAndUntouched() {
        val d = IdleDirector(Random(1))
        assertNull(d.update(100_000, 0, calm = false, everySec = 10, hasTail = true))
        assertNull(d.update(1_000, 0, calm = true, everySec = 10, hasTail = true))
        val play = d.update(100_000, 0, calm = true, everySec = 10, hasTail = false)
        assertNotNull(play)
        assertTrue(play!!.anim != IdleAnim.TAIL)
        assertNull(d.update(100_500, lastTouchMs = 100_400, calm = true, everySec = 10, hasTail = false))
    }

    // ------------------------------------------------------------ touch zones
    @Test
    fun petZones() {
        val g = BuddyGeometry.layout(1000f, 1000f)
        assertEquals(PetZone.EARS, BuddyGeometry.zoneAt(g, g.cx - g.bw * 0.30f, g.top - g.bh * 0.05f))
        assertEquals(PetZone.CHEEK, BuddyGeometry.zoneAt(g, g.cx + g.blushDx, g.blushY))
        assertEquals(PetZone.BELLY, BuddyGeometry.zoneAt(g, g.cx, g.bottom - 5f))
        assertEquals(PetZone.HEAD, BuddyGeometry.zoneAt(g, g.cx, g.top + g.bh * 0.2f))
        assertNull(BuddyGeometry.zoneAt(g, 5f, 5f))
    }

    // ------------------------------------------------------------ sensors
    @Test
    fun darkRoomHysteresis() {
        val dark = Hysteresis(enterBelow = 3f, exitAbove = 8f)
        assertEquals(listOf(false, true, true, true, false), listOf(10f, 2f, 5f, 7.9f, 9f).map(dark::update))
    }

    @Test
    fun shakeNeedsSeveralJoltsAndHasCooldown() {
        val d = ShakeDetector()
        fun jolt(t: Long) = d.update(30f, 0f, 0f, t).also { d.update(0f, 0f, 9.81f, t + 50) }
        assertFalse(jolt(0)); assertFalse(jolt(200)); assertTrue(jolt(400))
        assertFalse(jolt(600)); assertFalse(jolt(800)); assertFalse(jolt(1000)) // cooldown
        val slow = ShakeDetector()
        listOf(0L, 1500L, 3000L).forEach { assertFalse(slow.update(30f, 0f, 0f, it).also { _ -> slow.update(0f, 0f, 9.8f, it + 10) }) }
    }

    @Test
    fun faceDownAfterHolding() {
        val f = FaceDownDetector(holdMs = 1000)
        assertFalse(f.update(-9.8f, 0)); assertFalse(f.update(-9.8f, 900)); assertTrue(f.update(-9.8f, 1100))
        assertFalse(f.update(9.8f, 1200))
    }

    @Test
    fun tiltFollowsScreenRotation() {
        assertEquals(-1f to 2f, Tilt.toScreen(-1f, 2f, 0))
        assertEquals(-2f to -1f, Tilt.toScreen(-1f, 2f, 90))
        assertEquals(-1f, Tilt.gazeX(9f), 0f)
    }

    // ------------------------------------------------------------ weather
    @Test
    fun openMeteoParsing() {
        val w = WeatherApi.parseForecast("""{"current":{"temperature_2m":24.3,"weather_code":63,"is_day":0}}""", 5)!!
        assertEquals("rain", w.condition)
        assertFalse(w.isDay)
        assertNull(WeatherApi.parseForecast("""{"current":{}}""", 0))
        val p = WeatherApi.parseGeocode("""{"results":[{"name":"Pune","latitude":18.52,"longitude":73.86,"country_code":"IN"}]}""")!!
        assertEquals("Pune, IN", p.name)
        assertNull(WeatherApi.parseGeocode("""{"generationtime_ms":0.1}"""))
        assertEquals(listOf("clear", "partly", "fog", "drizzle", "rain", "snow", "storm"),
            listOf(0, 2, 45, 53, 81, 75, 96).map(WeatherApi::condition))
        assertTrue(WeatherApi.geocodeUrl("New Delhi").endsWith("name=New+Delhi"))
    }

    // ------------------------------------------------------------ synth
    @Test
    fun soundsAreAudibleAndDontClip() {
        for (type in listOf("rain", "brown", "pink")) {
            val buf = ShortArray(22050)
            NoiseSource(type, Random(1)).fill(buf, 22050, 0.5f)
            val peak = buf.maxOf { abs(it.toInt()) }
            assertTrue("$type too quiet: $peak", peak > 1000)
            assertTrue("$type clipped", peak <= Short.MAX_VALUE / 2 + 1)
        }
        val chime = Tones.chime(22050, 0.4f)
        assertEquals(22050 * (220 + 220 + 420) / 1000, chime.size)
    }
}
