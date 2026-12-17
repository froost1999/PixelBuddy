package com.king.buddy.core.audio

import com.king.buddy.core.brain.MoodDef
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * A chirpy "Animalese"-style voice: every letter of the speech bubble becomes a tiny
 * squeak, vowels a bit higher, with the pitch set by personality and mood.
 */
object Babble {
    data class Voice(val pitch: Float = 1f, val speed: Float = 1f)

    private const val VOWELS = "aeiouy"
    const val MAX_SYLLABLES = 28

    fun voiceFor(personality: String, mood: MoodDef?): Voice {
        var v = when (personality) {
            "shy" -> Voice(1.25f, 0.9f)
            "sassy" -> Voice(0.9f, 1.2f)
            "sleepy" -> Voice(0.82f, 0.75f)
            else -> Voice(1.08f, 1.05f)
        }
        if (mood != null) {
            val up = mood.eyes in setOf("happy", "heart", "sparkle", "squeeze") || mood.mouth == "grin"
            val down = mood.eyes in setOf("teary", "sleepy") || mood.mouth in setOf("frown", "wavy")
            v = when {
                up -> v.copy(pitch = v.pitch * 1.1f)
                down -> v.copy(pitch = v.pitch * 0.88f, speed = v.speed * 0.85f)
                else -> v
            }
        }
        return v
    }

    /** Letters to speak, with null for a short pause (spaces and punctuation). Emoji are skipped. */
    fun syllables(text: String, max: Int = MAX_SYLLABLES): List<Char?> {
        val out = mutableListOf<Char?>()
        var count = 0
        for (c in text.lowercase()) {
            if (count >= max) break
            when {
                c.isLetter() -> { out += c; count++ }
                c.isWhitespace() || c in ".,!?…~" -> if (out.isNotEmpty() && out.last() != null) out += null
            }
        }
        while (out.isNotEmpty() && out.last() == null) out.removeAt(out.size - 1)
        return out
    }

    fun render(text: String, sampleRate: Int, voice: Voice = Voice(), volume: Float = 0.3f, random: Random = Random.Default): ShortArray {
        val syl = syllables(text)
        if (syl.isEmpty()) return ShortArray(0)
        val excited = text.contains('!')
        val asks = text.trimEnd().endsWith("?")
        val lastLetter = syl.indexOfLast { it != null }
        val out = ArrayList<Short>(sampleRate)
        val gap = sampleRate * 14 / 1000
        val pause = (sampleRate * 55 / 1000 / voice.speed).toInt()
        syl.forEachIndexed { i, c ->
            if (c == null) {
                repeat(pause) { out += 0 }
                return@forEachIndexed
            }
            val vowel = c in VOWELS
            val shade = 1f + ((c.code % 7) - 3) * 0.035f
            var f0 = 430.0 * voice.pitch * shade * (if (vowel) 1.18 else 1.0) * (if (excited) 1.08 else 1.0)
            f0 += random.nextDouble(-12.0, 12.0)
            val rising = asks && i == lastLetter
            val n = (sampleRate * (if (vowel) 70 else 52) / 1000 / voice.speed).toInt().coerceAtLeast(8)
            var phase = 0.0
            for (k in 0 until n) {
                val t = k.toDouble() / n
                val bend = if (rising) 1.0 + 0.25 * t else 1.12 - 0.12 * t // a little "bwip"
                phase += 2 * PI * f0 * bend / sampleRate
                val env = minOf(1.0, k / (sampleRate * 0.004)) * exp(-3.2 * t)
                val wave = 0.75 * sin(phase) + 0.25 * sin(2 * phase)
                out += (wave * env * volume * Short.MAX_VALUE).toInt().toShort()
            }
            repeat(gap) { out += 0 }
        }
        return out.toShortArray()
    }
}
