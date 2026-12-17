package com.hindiawaaz.app

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mastering for spoken audio, the chain a podcast or video voice-over gets:
 * rumble cut, less mud and more presence, softer "s", gentle compression, the same loudness for every sentence
 * (-16 LUFS, the usual target for podcasts and online video) and a peak limit (-1.5 dBFS) so nothing clips after encoding.
 */
object Master {
    const val TARGET_LUFS = -16.0
    private const val CEILING = 0.84f // -1.5 dBFS

    fun process(input: FloatArray, rate: Int): FloatArray {
        if (input.isEmpty()) return input
        var x = input.copyOf()
        Biquad.highPass(rate, 80.0, 0.707).run(x)
        Biquad.peak(rate, 300.0, 1.0, -1.5).run(x)
        Biquad.peak(rate, 3200.0, 0.9, 2.0).run(x)
        deEss(x, rate)
        gainTo(x, rate, -20.0)
        compress(x, rate)
        gainTo(x, rate, TARGET_LUFS)
        x = limit(x, rate)
        fade(x, rate)
        return x
    }

    // ---- Loudness (ITU-R BS.1770: K-weighting, 400 ms blocks, absolute and relative gates) ----

    fun loudness(x: FloatArray, rate: Int): Double {
        val k = x.copyOf()
        Biquad.highShelf(rate, 1681.97, 0.7071, 4.0).run(k)
        Biquad.highPass(rate, 38.135, 0.5003).run(k)
        val block = (0.4 * rate).toInt()
        val hop = block / 4
        val powers = ArrayList<Double>()
        if (k.size < block) powers += meanSquare(k, 0, k.size)
        else { var s = 0; while (s + block <= k.size) { powers += meanSquare(k, s, block); s += hop } }
        fun lufs(p: Double) = -0.691 + 10 * log10(max(p, 1e-12))
        val abs = powers.filter { lufs(it) > -70 }
        if (abs.isEmpty()) return -70.0
        val rel = lufs(abs.average()) - 10
        val gated = abs.filter { lufs(it) > rel }
        return lufs((gated.ifEmpty { abs }).average())
    }

    private fun meanSquare(x: FloatArray, from: Int, n: Int): Double {
        var s = 0.0
        for (i in from until from + n) s += x[i].toDouble() * x[i]
        return s / max(n, 1)
    }

    private fun gainTo(x: FloatArray, rate: Int, lufs: Double) {
        val now = loudness(x, rate)
        if (now <= -69) return
        val g = 10.0.pow((lufs - now) / 20).coerceIn(0.05, 30.0).toFloat()
        for (i in x.indices) x[i] *= g
    }

    // ---- Dynamics ----

    /** Turns down the 5.5 kHz+ band only while it is loud next to the rest (sharp "s", "sh"). */
    private fun deEss(x: FloatArray, rate: Int) {
        if (rate < 16000) return
        val hi = x.copyOf()
        Biquad.highPass(rate, 5500.0, 0.707).run(hi)
        Biquad.highPass(rate, 5500.0, 0.707).run(hi)
        val c = exp(-1.0 / (0.005 * rate))
        var eh = 0.0; var ef = 0.0
        for (i in x.indices) {
            eh = c * eh + (1 - c) * hi[i] * hi[i]
            ef = c * ef + (1 - c) * x[i] * x[i]
            val r = sqrt(eh / (ef + 1e-12))
            val g = if (r > 0.45) (0.45 / r).coerceAtLeast(0.35) else 1.0
            x[i] -= (hi[i] * (1 - g)).toFloat()
        }
    }

    /** 2:1 above -18 dBFS (only the loud peaks, a few dB) with a soft knee; 10 ms attack, 200 ms release. */
    private fun compress(x: FloatArray, rate: Int) {
        val thr = -18.0; val ratio = 2.0; val knee = 6.0
        val att = exp(-1.0 / (0.010 * rate)); val rel = exp(-1.0 / (0.2 * rate))
        var env = 0.0
        for (i in x.indices) {
            val a = abs(x[i]).toDouble()
            env = if (a > env) att * env + (1 - att) * a else rel * env + (1 - rel) * a
            val db = 20 * log10(env + 1e-9)
            val over = db - thr
            val cut = when {
                over <= -knee / 2 -> 0.0
                over >= knee / 2 -> over * (1 - 1 / ratio)
                else -> (1 - 1 / ratio) * (over + knee / 2).pow(2) / (2 * knee)
            }
            x[i] *= 10.0.pow(-cut / 20).toFloat()
        }
    }

    /** Look-ahead peak limiter: gain falls smoothly over 5 ms before a peak and recovers over 80 ms. */
    fun limit(x: FloatArray, rate: Int): FloatArray {
        val n = x.size
        val la = max(1, (0.005 * rate).toInt())
        val need = FloatArray(n) { val a = abs(x[it]); if (a > CEILING) CEILING / a else 1f }
        // Lowest need within the next la samples (sliding minimum).
        val ahead = FloatArray(n)
        val dq = ArrayDeque<Int>()
        for (i in n - 1 downTo 0) {
            while (dq.isNotEmpty() && need[dq.last()] >= need[i]) dq.removeLast()
            dq.addLast(i)
            while (dq.first() > i + la) dq.removeFirst()
            ahead[i] = need[dq.first()]
        }
        // Averaged over the last la samples: never above what any peak needs, but without steps.
        val out = FloatArray(n)
        var sum = 0.0
        val relK = 1 - exp(-1.0 / (0.08 * rate))
        var g = 1.0
        for (i in 0 until n) {
            sum += ahead[i]
            if (i >= la) sum -= ahead[i - la]
            val smooth = sum / min(i + 1, la)
            g = min(smooth, g + (1 - g) * relK)
            out[i] = (x[i] * g).toFloat().coerceIn(-CEILING, CEILING)
        }
        return out
    }

    private fun fade(x: FloatArray, rate: Int) {
        val n = min(x.size / 2, (0.005 * rate).toInt())
        for (i in 0 until n) { val g = i.toFloat() / n; x[i] *= g; x[x.size - 1 - i] *= g }
    }

    // ---- 24 kHz to 48 kHz for saved files (what video and podcast tools expect) ----

    private val HALF_BAND: FloatArray by lazy {
        val taps = 63; val m = taps / 2
        FloatArray(taps) { i ->
            val t = (i - m).toDouble()
            val sinc = if (t == 0.0) 0.5 else sin(PI * t / 2) / (PI * t)
            val w = 0.42 - 0.5 * cos(2 * PI * i / (taps - 1)) + 0.08 * cos(4 * PI * i / (taps - 1))
            (2 * sinc * w).toFloat()
        }
    }

    fun upsample2(x: FloatArray): FloatArray {
        val h = HALF_BAND; val m = h.size / 2
        val out = FloatArray(x.size * 2)
        for (i in out.indices) {
            var s = 0f
            // Only even positions of the zero-stuffed signal hold samples.
            var k = (i - m).let { if (it % 2 != 0) it + 1 else it }
            while (k <= i + m) {
                if (k >= 0 && k / 2 < x.size) s += x[k / 2] * h[k - i + m]
                k += 2
            }
            out[i] = s
        }
        return out
    }
}

/** RBJ cookbook second-order filter, run in place. */
class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    fun run(x: FloatArray) {
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in x.indices) {
            val v = x[i].toDouble()
            val y = b0 * v + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = v; y2 = y1; y1 = y
            x[i] = y.toFloat()
        }
    }

    companion object {
        private fun make(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) =
            Biquad(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)

        fun highPass(rate: Int, f: Double, q: Double): Biquad {
            val w = 2 * PI * f / rate; val al = sin(w) / (2 * q); val c = cos(w)
            return make((1 + c) / 2, -(1 + c), (1 + c) / 2, 1 + al, -2 * c, 1 - al)
        }

        fun peak(rate: Int, f: Double, q: Double, db: Double): Biquad {
            val a = 10.0.pow(db / 40); val w = 2 * PI * f / rate; val al = sin(w) / (2 * q); val c = cos(w)
            return make(1 + al * a, -2 * c, 1 - al * a, 1 + al / a, -2 * c, 1 - al / a)
        }

        fun highShelf(rate: Int, f: Double, q: Double, db: Double): Biquad {
            val a = 10.0.pow(db / 40); val w = 2 * PI * f / rate; val c = cos(w); val al = sin(w) / (2 * q)
            val sa = 2 * sqrt(a) * al
            return make(
                a * ((a + 1) + (a - 1) * c + sa), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - sa),
                (a + 1) - (a - 1) * c + sa, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - sa,
            )
        }
    }
}
