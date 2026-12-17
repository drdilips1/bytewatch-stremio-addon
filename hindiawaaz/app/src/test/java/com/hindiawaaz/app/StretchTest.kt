package com.hindiawaaz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StretchTest {
    private val rate = 24_000
    private val tone = FloatArray(rate * 2) { (0.5 * kotlin.math.sin(2 * Math.PI * 220 * it / rate)).toFloat() }

    @Test fun lengthFollowsSpeed() {
        for (s in listOf(0.7f, 1.5f, 2.0f)) {
            val y = Stretch.speed(tone, rate, s)
            assertEquals(tone.size / s, y.size.toFloat(), tone.size * 0.01f)
        }
        assertTrue(Stretch.speed(tone, rate, 1f) === tone)
    }

    @Test fun pitchStays() {
        // Count zero crossings per second: same pitch at 1.5x.
        fun zc(a: FloatArray) = (1 until a.size).count { (a[it - 1] < 0) != (a[it] < 0) } * rate.toDouble() / a.size
        val y = Stretch.speed(tone, rate, 1.5f)
        assertEquals(zc(tone), zc(y), zc(tone) * 0.05)
    }
}
