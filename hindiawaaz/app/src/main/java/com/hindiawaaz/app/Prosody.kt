package com.hindiawaaz.app

import kotlin.math.pow

/**
 * The rise at the end of a yes/no question. Measured on the engine: its questions end 3–6 semitones below the
 * rest of the sentence (statements fall further, but questions never rise), and a livelier temperature didn't
 * change that, only added mistakes. So the last part of a yes/no question is raised afterwards, the way Hindi
 * speakers end one ("आप चाय लेंगे↗?"). Questions asking कब, क्यों, कहाँ, कौन, कैसे… fall in Hindi and are left as made.
 */
object Prosody {
    private val WH = Regex("""(^|[\s,])(कब|क्यों|क्यूँ|क्यूं|कहाँ|कहां|किधर|कौन|कौनसा|कौनसी|कैसे|कैसा|कैसी|कितना|कितनी|कितने|किस|किसे|किसने|किसको|किसका|किसकी|किसके|किससे|किसमें)(?=[\s,?]|$)""")
    private val KYA_ELSEWHERE = Regex("""\S.*\sक्या(?=[\s,?]|$)""")

    /**
     * Whether [sentence] (as written) ends with a yes/no question: a "?" and no question word. "क्या" at the start
     * asks yes/no (क्या तुम आओगे?); "क्या" later in the sentence asks "what" (तुमने क्या खाया?).
     */
    fun risesAtEnd(sentence: String): Boolean {
        val t = sentence.trim().trimEnd('"', '\'', '\u201D', '\u2019', ')')
        if (!t.endsWith("?")) return false
        val words = t.trimStart('"', '\'', '\u201C', '\u2018', '(')
        if (WH.containsMatchIn(words)) return false
        if (KYA_ELSEWHERE.containsMatchIn(words) && !words.startsWith("क्या")) return false
        return true
    }

    /**
     * [x] with its last [seconds] of speech raised in pitch, smoothly from 0 to [semitones], its length unchanged.
     * TD-PSOLA: the voice's own cycles are found, then laid down closer together (a higher pitch) at the same pace,
     * so the words stay as they were. Unvoiced sounds (स, श, breaths) are copied as they are.
     */
    fun raiseEnd(x: FloatArray, rate: Int, semitones: Float = 4.5f, seconds: Float = 0.42f): FloatArray {
        val frame = rate / 100
        val n = x.size / frame
        if (n < 30) return x
        val rms = FloatArray(n) { f -> rmsOf(x, f * frame, frame) }
        val loud = rms.sorted()[(n * 0.9).toInt()]
        val lastVoiced = (n - 1 downTo 0).firstOrNull { rms[it] > loud * 0.12f } ?: return x
        val end = minOf(x.size, (lastVoiced + 3) * frame)
        val lead = rate / 10 // unchanged context first, faded into the raised part
        val riseLen = (seconds * rate).toInt()
        val start = maxOf(0, end - riseLen - lead)
        val tail = x.copyOfRange(start, end)
        if (tail.size < rate / 4) return x

        // Pitch period at each 10 ms (0 = unvoiced).
        val hop = frame
        val periods = IntArray(tail.size / hop + 1) { f -> period(tail, f * hop, rate, loud) }
        fun periodAt(i: Int) = periods[(i / hop).coerceIn(0, periods.lastIndex)]
        fun ratioAt(i: Int): Float {
            val p = ((i - lead).toFloat() / (tail.size - lead)).coerceIn(0f, 1f)
            return 2f.pow(semitones * p * p * (3 - 2 * p) / 12f)
        }

        // Analysis marks one period apart (10 ms apart where unvoiced).
        val marks = ArrayList<Int>()
        var a = 0
        while (a < tail.size) {
            marks += a
            a += periodAt(a).takeIf { it > 0 } ?: frame
        }
        val out = FloatArray(tail.size)
        val norm = FloatArray(tail.size)
        var t = 0.0
        var m = 0
        while (t < tail.size) {
            val ti = t.toInt()
            while (m + 1 < marks.size && kotlin.math.abs(marks[m + 1] - ti) <= kotlin.math.abs(marks[m] - ti)) m++
            val c = marks[m]
            val p = periodAt(c)
            val half = if (p > 0) p else frame
            for (k in -half until half) {
                val src = c + k
                val dst = ti + k
                if (src < 0 || src >= tail.size || dst < 0 || dst >= tail.size) continue
                val w = (0.5 + 0.5 * kotlin.math.cos(Math.PI * k / half)).toFloat()
                out[dst] += tail[src] * w
                norm[dst] += w
            }
            t += if (p > 0) half / ratioAt(ti).toDouble() else half.toDouble()
        }
        val y = x.copyOf()
        for (i in tail.indices) {
            val raised = if (norm[i] > 1e-3f) out[i] / norm[i] else tail[i]
            val fade = (i.toFloat() / lead).coerceIn(0f, 1f)
            y[start + i] = tail[i] * (1 - fade) + raised * fade
        }
        return y
    }

    private fun rmsOf(x: FloatArray, from: Int, len: Int): Float {
        var s = 0.0
        for (i in from until minOf(x.size, from + len)) s += x[i] * x[i]
        return kotlin.math.sqrt(s / len).toFloat()
    }

    /** The voice's period (samples) around [at], by autocorrelation over 40 ms, 70–400 Hz; 0 when unvoiced. */
    private fun period(x: FloatArray, at: Int, rate: Int, loud: Float): Int {
        val w = rate * 4 / 100
        // Near the end, the last full window is used.
        val from = (at - w / 2).coerceAtMost(x.size - w - rate / 70 - 1).coerceAtLeast(0)
        if (from + w + rate / 70 >= x.size) return 0
        if (rmsOf(x, from, w) < loud * 0.1f) return 0
        val lo = rate / 400
        val hi = rate / 70
        var e0 = 0.0
        for (i in 0 until w) e0 += x[from + i] * x[from + i]
        var best = 0
        var bestR = 0.0
        for (lag in lo..hi) {
            var r = 0.0
            var e1 = 0.0
            for (i in 0 until w) {
                r += x[from + i] * x[from + i + lag]
                e1 += x[from + i + lag] * x[from + i + lag]
            }
            val nr = r / kotlin.math.sqrt(e0 * e1 + 1e-12)
            if (nr > bestR) { bestR = nr; best = lag }
        }
        return if (bestR > 0.5) best else 0
    }
}
