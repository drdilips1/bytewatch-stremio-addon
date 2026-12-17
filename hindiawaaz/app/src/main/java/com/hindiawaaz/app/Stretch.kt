package com.hindiawaaz.app

/**
 * Speech made faster or slower without changing its pitch (WSOLA: overlapping 30 ms pieces, each placed where it
 * lines up best with the last, cross-faded). Used for the speed setting, so Listen and the saved file match.
 */
object Stretch {
    const val MIN = 0.7f
    const val MAX = 2.0f

    /** [x] at [rate] Hz played [speed] times as fast (0.7–2), same pitch. */
    fun speed(x: FloatArray, rate: Int, speed: Float): FloatArray {
        val s = speed.coerceIn(MIN, MAX)
        if (kotlin.math.abs(s - 1f) < 0.01f || x.size < rate / 10) return x
        val frame = rate * 30 / 1000
        val hop = frame / 2 // output step
        val search = rate * 10 / 1000
        val window = FloatArray(frame) { (0.5 - 0.5 * kotlin.math.cos(2 * Math.PI * it / frame)).toFloat() }
        val outLen = (x.size / s).toInt()
        val out = FloatArray(outLen + frame)
        val norm = FloatArray(outLen + frame)
        var prev = 0 // where the last piece was taken from
        var o = 0
        while (o < outLen) {
            val target = (o * s).toInt()
            // The piece that best continues the last one (natural continuation = prev + hop).
            val natural = prev + hop
            var best = target
            if (o > 0) {
                var bestScore = Double.NEGATIVE_INFINITY
                val lo = maxOf(0, target - search)
                val hi = minOf(x.size - frame, target + search)
                var c = lo
                while (c <= hi) {
                    var score = 0.0
                    var k = 0
                    while (k < hop) {
                        val a = natural + k
                        if (a >= x.size) break
                        score += x[a] * x[c + k]
                        k += 2
                    }
                    if (score > bestScore) { bestScore = score; best = c }
                    c += 2
                }
            }
            if (best + frame > x.size) best = maxOf(0, x.size - frame)
            for (k in 0 until frame) {
                if (best + k >= x.size || o + k >= out.size) break
                out[o + k] += x[best + k] * window[k]
                norm[o + k] += window[k]
            }
            prev = best
            o += hop
        }
        for (i in 0 until outLen) if (norm[i] > 1e-3f) out[i] /= norm[i]
        return out.copyOf(outLen)
    }
}
