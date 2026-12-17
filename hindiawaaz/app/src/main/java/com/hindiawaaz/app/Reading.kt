package com.hindiawaaz.app

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The user reading the script aloud: a teleprompter recording, sentence by sentence.
 * The microphone goes to a raw 16-bit file (any length); each tap on "next" or "again" starts a [Take].
 * The first [ROOM_SECONDS] are room tone, kept for taking the noise out.
 */
object Reading {
    const val ROOM_SECONDS = 1.0f

    /** Sentence [sentence] read from sample [start] to [end]. */
    data class Take(val sentence: Int, val start: Long, val end: Long)

    class Recording(val file: File, val rate: Int, val starts: List<Pair<Int, Long>>, val total: Long) {
        /** Samples [from, to) as floats. */
        fun read(from: Long, to: Long): FloatArray {
            val a = from.coerceIn(0, total); val b = to.coerceIn(a, total)
            val bytes = ByteArray(((b - a) * 2).toInt())
            RandomAccessFile(file, "r").use { it.seek(a * 2); it.readFully(bytes) }
            return Wav.Pcm(bytes, rate).toFloats()
        }
    }

    /** Records the microphone to [file]; [onLevel] gets the peak and seconds so far. */
    class Recorder(private val file: File, private val onLevel: (Float, Float) -> Unit) {
        @Volatile private var running = false
        @Volatile var samples = 0L
            private set
        var rate = 48_000
            private set
        private var thread: Thread? = null

        @SuppressLint("MissingPermission")
        fun start() {
            // 48 kHz keeps the crispness of the voice; some phones offer only 44.1 kHz.
            var rec: AudioRecord? = null
            for (r in intArrayOf(48_000, 44_100)) {
                val min = AudioRecord.getMinBufferSize(r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                if (min <= 0) continue
                val a = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, r, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, r))
                if (a.state == AudioRecord.STATE_INITIALIZED) { rec = a; rate = r; break }
                a.release()
            }
            val mic = rec ?: error("माइक्रोफ़ोन उपलब्ध नहीं है")
            running = true
            mic.startRecording()
            thread = Thread {
                val buf = ShortArray(rate / 20)
                val bytes = ByteArray(buf.size * 2)
                try {
                    file.outputStream().buffered(1 shl 16).use { out ->
                        while (running) {
                            val n = mic.read(buf, 0, buf.size)
                            if (n <= 0) continue
                            var peak = 0
                            for (i in 0 until n) {
                                val v = buf[i].toInt()
                                bytes[2 * i] = (v and 0xff).toByte(); bytes[2 * i + 1] = ((v shr 8) and 0xff).toByte()
                                peak = max(peak, abs(v))
                            }
                            out.write(bytes, 0, n * 2)
                            samples += n
                            onLevel(peak / 32768f, samples / rate.toFloat())
                            if (samples >= MAX_MINUTES * 60L * rate) running = false
                        }
                    }
                } finally {
                    runCatching { mic.stop() }
                    mic.release()
                }
            }.also { it.start() }
        }

        val isRunning get() = running

        fun stop(): Long {
            running = false
            thread?.join(3000)
            return samples
        }
    }

    const val MAX_MINUTES = 30

    /** The last take of each sentence, in script order; each ends where the next tap was (or the recording ended). */
    fun lastTakes(rec: Recording): List<Take> {
        val takes = rec.starts.mapIndexed { i, (s, at) ->
            val end = rec.starts.getOrNull(i + 1)?.second ?: rec.total
            Take(s, snap(rec, at), snap(rec, end).let { if (it <= at) end else it })
        }
        return takes.groupBy { it.sentence }.map { it.value.last() }.sortedBy { it.sentence }
    }

    /**
     * A tap moved into the pause near it: people tap a little after starting to speak or before stopping.
     * The longest quiet stretch wins (a gap between words is as quiet as a pause, but much shorter), nearer ones
     * breaking ties; the cut is in its middle.
     */
    fun snap(rec: Recording, at: Long): Long {
        if (at >= rec.total) return rec.total
        val r = rec.rate
        val from = max(0L, at - r.toLong())
        val x = rec.read(from, min(rec.total, at + (0.4 * r).toLong()))
        val hop = r / 100
        val n = x.size / hop
        if (n < 4) return at
        val e = DoubleArray(n) { f -> var s = 0.0; for (i in f * hop until (f + 1) * hop) s += x[i].toDouble() * x[i]; s / hop }
        val quiet = (e.minOrNull() ?: 0.0) * 10 + 1e-10
        var best = -1.0; var cut = at
        var f = 0
        while (f < n) {
            if (e[f] > quiet) { f++; continue }
            val s0 = f
            while (f < n && e[f] <= quiet) f++
            val mid = from + (s0 + f) * hop / 2
            val score = (f - s0) / 100.0 - 0.3 * abs(mid - at).toDouble() / r
            if (score > best) { best = score; cut = mid }
        }
        return cut
    }

    // ---- Noise reduction: spectral subtraction against the room tone ----

    private const val N = 1024
    private const val HOP = N / 4
    private val WINDOW = FloatArray(N) { (0.5 - 0.5 * cos(2 * PI * it / N)).toFloat() }

    /** The room's noise per frequency, from the silent first second (null if it is too quiet to matter). */
    fun noiseProfile(rec: Recording): FloatArray? {
        val x = rec.read((0.15 * rec.rate).toLong(), (ROOM_SECONDS * rec.rate * 0.95).toLong())
        if (x.size < N * 2) return null
        val acc = FloatArray(N / 2 + 1)
        var frames = 0
        var p = 0
        while (p + N <= x.size) {
            val (re, im) = fft(x, p)
            for (k in acc.indices) acc[k] += sqrt(re[k] * re[k] + im[k] * im[k])
            frames++; p += HOP
        }
        for (k in acc.indices) acc[k] /= frames
        val rms = sqrt(x.sumOf { it.toDouble() * it } / x.size)
        return if (rms < 1e-4) null else acc
    }

    /** [x] with the room's steady noise taken out (by up to about 18 dB, smoothed so it does not warble). */
    fun clean(x: FloatArray, rate: Int, noise: FloatArray?): FloatArray {
        if (noise == null || x.size < N) return x
        val out = FloatArray(x.size + N)
        val norm = FloatArray(x.size + N)
        val prev = FloatArray(N / 2 + 1) { 1f }
        val padded = FloatArray(x.size + N).also { System.arraycopy(x, 0, it, N / 2, x.size) }
        var p = 0
        while (p + N <= padded.size) {
            val (re, im) = fft(padded, p)
            val g = FloatArray(re.size)
            for (k in re.indices) {
                val mag2 = re[k] * re[k] + im[k] * im[k]
                val n2 = 2.2f * noise[k] * noise[k]
                g[k] = max(0.13f, (mag2 - n2) / (mag2 + 1e-12f)).coerceAtMost(1f)
            }
            for (k in g.indices) {
                // Smoothed across neighbouring frequencies and falling slowly over time: no "musical" chirps.
                val s = (g[max(0, k - 1)] + g[k] + g[min(g.lastIndex, k + 1)]) / 3
                val v = max(s, prev[k] * 0.7f)
                prev[k] = v
                re[k] *= v; im[k] *= v
            }
            val y = ifft(re, im)
            for (i in 0 until N) { out[p + i] += y[i] * WINDOW[i]; norm[p + i] += WINDOW[i] * WINDOW[i] }
            p += HOP
        }
        return FloatArray(x.size) { i -> val j = i + N / 2; if (norm[j] > 1e-3f) out[j] / norm[j] else 0f }
    }

    /**
     * The spoken part of a take: silence before and after trimmed to a short margin (long pauses tightened);
     * null when nothing was said.
     */
    fun speech(x: FloatArray, rate: Int): FloatArray? {
        val frame = rate / 100
        val n = x.size / frame
        if (n < 5) return null
        val rms = FloatArray(n) { f -> var e = 0.0; for (i in f * frame until (f + 1) * frame) e += x[i] * x[i]; sqrt(e / frame).toFloat() }
        val loud = rms.sorted()[(n * 0.95).toInt()]
        if (loud < 0.003f) return null
        val on = rms.indexOfFirst { it > loud * 0.06f }
        val off = rms.indexOfLast { it > loud * 0.06f }
        if (on < 0 || off - on < 10) return null
        val a = max(0, (on - 12) * frame)
        val b = min(x.size, (off + 20) * frame)
        return x.copyOfRange(a, b)
    }

    // ---- FFT (radix 2) ----

    private fun fft(x: FloatArray, at: Int): Pair<FloatArray, FloatArray> {
        val re = FloatArray(N) { x[at + it] * WINDOW[it] }
        val im = FloatArray(N)
        transform(re, im, false)
        return re.copyOf(N / 2 + 1) to im.copyOf(N / 2 + 1)
    }

    private fun ifft(reHalf: FloatArray, imHalf: FloatArray): FloatArray {
        val re = FloatArray(N); val im = FloatArray(N)
        for (k in reHalf.indices) { re[k] = reHalf[k]; im[k] = imHalf[k] }
        for (k in 1 until N / 2) { re[N - k] = reHalf[k]; im[N - k] = -imHalf[k] }
        transform(re, im, true)
        return FloatArray(N) { re[it] / N }
    }

    private fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = 2 * PI / len * (if (inverse) 1 else -1)
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }
}
