package com.king.buddy.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.king.buddy.core.audio.Babble
import com.king.buddy.core.audio.NoiseSource
import com.king.buddy.core.audio.Tones
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

private const val RATE = 22_050

private fun track(usage: Int, mode: Int, bytes: Int): AudioTrack =
    AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        )
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
        )
        .setTransferMode(mode)
        .setBufferSizeInBytes(bytes)
        .build()

/** Tiny boops, chimes and a purr vibration. Everything is generated, no sound files. */
class SoundFx(context: Context) {
    private val player = Executors.newSingleThreadExecutor()
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }
    private val boop = Tones.chirp(RATE, 90, 660.0, 990.0, 0.35f)
    private val boopLow = Tones.chirp(RATE, 120, 520.0, 330.0, 0.35f)
    private val chime = Tones.chime(RATE, 0.45f)

    private val babbling = AtomicBoolean(false)

    /** Runs on the player thread. */
    private fun playNow(samples: ShortArray, usage: Int) {
        if (samples.isEmpty()) return
        val t = try { track(usage, AudioTrack.MODE_STATIC, samples.size * 2) } catch (e: Exception) { return }
        try {
            t.write(samples, 0, samples.size)
            t.play()
            Thread.sleep(samples.size * 1000L / RATE + 60)
        } catch (e: Exception) {
            // audio device busy; a missed boop is fine
        } finally {
            t.release()
        }
    }

    private fun play(samples: ShortArray, usage: Int = AudioAttributes.USAGE_GAME) {
        player.execute { playNow(samples, usage) }
    }

    /** Chirpy Animal-Crossing-style speech for [text]. Skipped if it's already talking. */
    fun babble(text: String, voice: Babble.Voice) {
        if (!babbling.compareAndSet(false, true)) return
        player.execute {
            try {
                playNow(Babble.render(text, RATE, voice, volume = 0.26f), AudioAttributes.USAGE_GAME)
            } finally {
                babbling.set(false)
            }
        }
    }

    fun boop(high: Boolean = true) = play(if (high) boop else boopLow)
    fun chime(alarm: Boolean = false) = play(chime, if (alarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION)

    fun purr() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val timings = LongArray(18) { 35L }
        val effect = if (v.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, IntArray(18) { if (it % 2 == 0) 70 else 20 }, -1)
        } else {
            VibrationEffect.createWaveform(LongArray(10) { if (it % 2 == 0) 0L else 30L }, -1)
        }
        v.vibrate(effect)
    }

    fun tap() {
        val v = vibrator ?: return
        if (v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(18, if (v.hasAmplitudeControl()) 90 else VibrationEffect.DEFAULT_AMPLITUDE))
    }

    fun buzz() {
        val v = vibrator ?: return
        if (v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 200, 300), -1))
    }
}

/** Rain / brown / pink noise for bedside mode, streamed from a generator. */
class SleepSounds {
    @Volatile private var running = false
    private var worker: Thread? = null

    val playing get() = running

    fun start(type: String, stopAfterMin: Int) {
        stop()
        if (type == "off") return
        running = true
        val endAt = if (stopAfterMin > 0) System.currentTimeMillis() + stopAfterMin * 60_000L else Long.MAX_VALUE
        worker = thread(name = "buddy-sleep", isDaemon = true) {
            val buf = ShortArray(RATE / 10)
            val t = try {
                track(AudioAttributes.USAGE_MEDIA, AudioTrack.MODE_STREAM, buf.size * 4)
            } catch (e: Exception) {
                running = false
                return@thread
            }
            val noise = NoiseSource(type)
            var vol = 0f
            try {
                t.play()
                while (running) {
                    val left = endAt - System.currentTimeMillis()
                    if (left <= 0) break
                    val target = if (left < 60_000) left / 60_000f * 0.6f else 0.6f // fade out over the last minute
                    vol += (target - vol) * 0.05f
                    noise.fill(buf, RATE, vol)
                    t.write(buf, 0, buf.size)
                }
            } catch (e: Exception) {
                // device went away
            } finally {
                running = false
                try { t.stop() } catch (e: IllegalStateException) {}
                t.release()
            }
        }
    }

    fun stop() {
        running = false
        worker?.join(500)
        worker = null
    }
}
