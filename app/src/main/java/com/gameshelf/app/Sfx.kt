package com.gameshelf.app

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Menu sound effects. They are original sounds synthesised in code the first time the app runs
 * (soft bell tones and whooshes), saved as small WAV files in the cache and played with SoundPool.
 */
object Sfx {
    enum class Sound { MOVE, SELECT, BACK, OPEN, LAUNCH, BOOT }

    @Volatile var enabled = true

    private const val RATE = 44100
    private const val VERSION = 1
    private var pool: SoundPool? = null
    private val ids = ConcurrentHashMap<Sound, Int>()
    private val ready = ConcurrentHashMap.newKeySet<Int>()

    fun init(ctx: Context) {
        if (pool != null) return
        val p = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        pool = p
        p.setOnLoadCompleteListener { _, id, status -> if (status == 0) ready += id }
        val dir = File(ctx.applicationContext.cacheDir, "sfx-v$VERSION").apply { mkdirs() }
        Thread {
            // The boot sound first, so the intro can start as soon as possible.
            for (s in listOf(Sound.BOOT) + Sound.entries.filter { it != Sound.BOOT }) {
                val f = File(dir, s.name.lowercase() + ".wav")
                runCatching {
                    if (!f.exists()) writeWav(f, synth(s))
                    ids[s] = p.load(f.path, 1)
                }
            }
        }.start()
    }

    fun isReady(s: Sound): Boolean = ids[s]?.let { it in ready } == true

    /** Every sound is normalised, so the quiet ones are played quieter here. */
    private fun defaultVolume(s: Sound) = when (s) {
        Sound.MOVE -> 0.3f
        Sound.SELECT, Sound.BACK, Sound.OPEN -> 0.5f
        Sound.LAUNCH -> 0.75f
        Sound.BOOT -> 0.85f
    }

    fun play(s: Sound, volume: Float = defaultVolume(s)) {
        if (!enabled) return
        val p = pool ?: return
        val id = ids[s] ?: return
        if (id in ready) p.play(id, volume, volume, 1, 0, 1f)
    }

    // ---------- Synthesis ----------

    private fun synth(s: Sound): FloatArray = when (s) {
        // A soft, short wooden "tick".
        Sound.MOVE -> render(0.09f) { t -> bell(1480f, t, 0f, 0.016f) * 0.45f + bell(2960f, t, 0f, 0.007f) * 0.12f }

        // Two bright notes going up.
        Sound.SELECT -> render(0.45f) { t ->
            bell(880f, t, 0f, 0.07f) * 0.42f + bell(1318.5f, t, 0.055f, 0.13f) * 0.42f
        }

        // The same, going down.
        Sound.BACK -> render(0.38f) { t ->
            bell(1046.5f, t, 0f, 0.06f) * 0.38f + bell(784f, t, 0.05f, 0.11f) * 0.38f
        }

        // Airy whoosh with a soft note on top.
        Sound.OPEN -> whoosh(0.32f, 900f, 3200f, 0.18f).also { buf ->
            for (i in buf.indices) {
                val t = i.toFloat() / RATE
                buf[i] += bell(659.3f, t, 0.03f, 0.14f) * 0.22f + bell(987.8f, t, 0.07f, 0.16f) * 0.16f
            }
        }

        // Rising sweep, whoosh and a sparkling chord: the game is starting.
        Sound.LAUNCH -> {
            val len = 1.25f
            val buf = whoosh(len, 300f, 5000f, 0.22f)
            var phase = 0.0
            for (i in buf.indices) {
                val t = i.toFloat() / RATE
                val sweep = min(t / 0.42f, 1f)
                val freq = 220f * Math.pow(4.0, sweep.toDouble()).toFloat()
                phase += 2 * PI * freq / RATE
                val sweepEnv = if (t < 0.42f) sweep * sweep else exp(-(t - 0.42f) / 0.05f)
                buf[i] += sin(phase).toFloat() * sweepEnv * 0.16f
                buf[i] += chord(t, 0.42f, 0.5f, floatArrayOf(880f, 1108.7f, 1318.5f, 1760f)) * 0.22f
            }
            buf
        }

        // Startup: a warm pad swelling up, a rising arpeggio and a big bell chord.
        Sound.BOOT -> {
            val len = 3.6f
            val buf = FloatArray((len * RATE).toInt())
            val pad = floatArrayOf(110f, 164.8f, 220f, 277.2f, 329.6f)
            val arp = floatArrayOf(440f, 554.4f, 659.3f, 880f, 1108.7f)
            for (i in buf.indices) {
                val t = i.toFloat() / RATE
                val padEnv = min(t / 1.5f, 1f).let { it * it } * (if (t > 1.75f) exp(-(t - 1.75f) / 1.1f) else 1f)
                var v = 0f
                for ((k, f) in pad.withIndex()) {
                    // Two slightly detuned voices per note make it shimmer.
                    v += (sin(2 * PI * f * t) + sin(2 * PI * f * 1.004 * t + k)).toFloat() * 0.06f
                }
                v *= padEnv
                for ((k, f) in arp.withIndex()) v += bell(f, t, 0.55f + k * 0.22f, 0.35f) * 0.14f
                v += chord(t, 1.75f, 1.3f, floatArrayOf(440f, 659.3f, 880f, 1108.7f, 1318.5f)) * 0.3f
                buf[i] = v
            }
            buf
        }
    }

    private inline fun render(seconds: Float, f: (Float) -> Float): FloatArray =
        FloatArray((seconds * RATE).toInt()) { i -> f(i.toFloat() / RATE) }

    private fun env(t: Float, start: Float, attack: Float, tau: Float): Float {
        val x = t - start
        if (x < 0f) return 0f
        val a = if (attack > 0f) min(1f, x / attack) else 1f
        return a * exp(-x / tau)
    }

    /** A bell-like note: a sine with a few soft overtones and a fast attack. */
    private fun bell(freq: Float, t: Float, start: Float, tau: Float): Float {
        val e = env(t, start, 0.003f, tau)
        if (e == 0f) return 0f
        val x = (t - start).toDouble()
        return e * (sin(2 * PI * freq * x) + 0.3 * sin(2 * PI * freq * 2.0 * x) * exp(-x / (tau * 0.5)) +
            0.12 * sin(2 * PI * freq * 3.01 * x) * exp(-x / (tau * 0.3))).toFloat()
    }

    private fun chord(t: Float, start: Float, tau: Float, notes: FloatArray): Float {
        var v = 0f
        for ((k, f) in notes.withIndex()) v += bell(f, t, start + k * 0.012f, tau * (1f - k * 0.08f))
        return v / notes.size * 1.6f
    }

    /** Noise through a low-pass filter that opens from [fromHz] to [toHz] and back. */
    private fun whoosh(seconds: Float, fromHz: Float, toHz: Float, level: Float): FloatArray {
        val n = (seconds * RATE).toInt()
        val out = FloatArray(n)
        val rnd = Random(7)
        var lp = 0f
        for (i in 0 until n) {
            val p = i.toFloat() / n
            val shape = sin(PI * p).toFloat()
            val cutoff = fromHz + (toHz - fromHz) * shape
            val a = (1f - exp(-2f * PI.toFloat() * cutoff / RATE))
            lp += a * ((rnd.nextFloat() * 2f - 1f) - lp)
            out[i] = lp * shape * shape * level
        }
        return out
    }

    private fun writeWav(file: File, samples: FloatArray) {
        // Soft-limit, then normalise to a comfortable level.
        var peak = 0.0001f
        for (i in samples.indices) {
            samples[i] = tanh(samples[i] * 1.2f)
            peak = maxOf(peak, abs(samples[i]))
        }
        val gain = 0.85f / peak
        // Tiny fade at both ends avoids clicks.
        val fade = min(256, samples.size / 4)
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in samples.indices) {
            var v = samples[i] * gain
            if (i < fade) v *= i.toFloat() / fade
            if (i >= samples.size - fade) v *= (samples.size - 1 - i).toFloat() / fade
            data.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        }
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.capacity()); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.capacity())
        }
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { it.write(header.array()); it.write(data.array()) }
        tmp.renameTo(file)
    }
}
