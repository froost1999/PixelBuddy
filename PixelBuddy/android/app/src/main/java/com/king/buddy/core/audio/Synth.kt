package com.king.buddy.core.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Procedural sounds, so the app ships with no audio files. 16-bit mono PCM. */
class NoiseSource(private val type: String, private val random: Random = Random.Default) {
    private var brown = 0.0
    private var b0 = 0.0; private var b1 = 0.0; private var b2 = 0.0
    private var b3 = 0.0; private var b4 = 0.0; private var b5 = 0.0; private var b6 = 0.0
    private var drop = 0.0
    private var dropPhase = 0.0
    private var dropFreq = 0.0

    private fun white() = random.nextDouble() * 2 - 1

    private fun pink(): Double { // Paul Kellet's filter
        val w = white()
        b0 = 0.99886 * b0 + w * 0.0555179; b1 = 0.99332 * b1 + w * 0.0750759
        b2 = 0.96900 * b2 + w * 0.1538520; b3 = 0.86650 * b3 + w * 0.3104856
        b4 = 0.55000 * b4 + w * 0.5329522; b5 = -0.7616 * b5 - w * 0.0168980
        val out = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362
        b6 = w * 0.115926
        return out * 0.11
    }

    fun fill(buf: ShortArray, sampleRate: Int, volume: Float) {
        for (i in buf.indices) {
            val v = when (type) {
                "brown" -> { brown = (brown + 0.02 * white()) / 1.02; brown * 3.5 }
                "pink" -> pink()
                else -> { // rain: soft pink bed plus occasional droplets
                    if (drop < 0.001 && random.nextDouble() < 18.0 / sampleRate) {
                        drop = 0.25 + random.nextDouble() * 0.3; dropFreq = 1800.0 + random.nextDouble() * 2200; dropPhase = 0.0
                    }
                    dropPhase += 2 * PI * dropFreq / sampleRate
                    val d = drop * sin(dropPhase)
                    drop *= 0.9975
                    pink() * 0.8 + d * 0.3
                }
            }
            buf[i] = (v.coerceIn(-1.0, 1.0) * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }
}

object Tones {
    /** A short sweep from f0 to f1 Hz, with a soft fade in and out ("boop"). */
    fun chirp(sampleRate: Int, ms: Int, f0: Double, f1: Double, volume: Float): ShortArray {
        val n = sampleRate * ms / 1000
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            phase += 2 * PI * (f0 + (f1 - f0) * t) / sampleRate
            val env = minOf(1.0, t * 12) * exp(-4 * t)
            out[i] = (sin(phase) * env * volume * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    /** Three rising notes, used for the alarm and finished focus sessions. */
    fun chime(sampleRate: Int, volume: Float): ShortArray =
        chirp(sampleRate, 220, 784.0, 784.0, volume) + chirp(sampleRate, 220, 988.0, 988.0, volume) +
            chirp(sampleRate, 420, 1175.0, 1175.0, volume)
}
