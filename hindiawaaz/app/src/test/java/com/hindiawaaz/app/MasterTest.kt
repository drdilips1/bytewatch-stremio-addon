package com.hindiawaaz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MasterTest {
    private val rate = 24000

    /** Speech-like test: a 150 Hz voice with harmonics, uneven loudness, quiet and loud halves. */
    private fun voice(seconds: Double, level: Float): FloatArray = FloatArray((seconds * rate).toInt()) { i ->
        val t = i.toDouble() / rate
        val am = 0.6 + 0.4 * sin(2 * PI * 3 * t)
        (level * am * (sin(2 * PI * 150 * t) + 0.5 * sin(2 * PI * 300 * t) + 0.3 * sin(2 * PI * 1200 * t))).toFloat()
    }

    @Test fun reachesTargetLoudnessWithoutClipping() {
        for (level in listOf(0.02f, 0.2f, 0.9f)) {
            val y = Master.process(voice(3.0, level), rate)
            assertEquals(6 * rate, y.size)
            assertEquals("level $level", Master.TARGET_LUFS, Master.loudness(y, 2 * rate), 1.2)
            assertTrue(y.maxOf { abs(it) } <= 0.851f)
        }
    }

    @Test fun limiterKeepsPeaksUnderCeiling() {
        val x = FloatArray(rate) { if (it % 2000 == 0) 3f else 0.1f * sin(it * 0.05f) }
        assertTrue(Master.limit(x, rate).maxOf { abs(it) } <= 0.851f)
    }

    @Test fun upsampleKeepsTone() {
        val x = FloatArray(2400) { sin(2 * PI * 1000 * it / rate).toFloat() }
        val y = Master.upsample2(x)
        assertEquals(4800, y.size)
        for (i in 200 until 4600) assertEquals(sin(2 * PI * 1000 * i / (2 * rate)), y[i].toDouble(), 0.02)
    }

    /** Masters real engine output for listening checks, when HA_MASTER_IN (a folder of 24 kHz WAVs) is given. */
    @Test fun realSpeech() {
        val dir = System.getenv("HA_MASTER_IN") ?: return
        val out = File(System.getenv("HA_MASTER_OUT") ?: return).apply { mkdirs() }
        System.getenv("HA_AIR")?.let { Master.airDb = it.toDouble() }
        System.getenv("HA_SHELF")?.let { Master.shelfDb = it.toDouble() }
        File(dir).listFiles { f -> f.name.endsWith(".wav") }!!.sorted().forEach { f ->
            val x = Wav.read(f).toFloats()
            val y = Master.process(x, rate)
            println("REAL ${f.name}: ${"%.1f".format(Master.loudness(x, rate))} -> ${"%.1f".format(Master.loudness(y, 2 * rate))} LUFS")
            Wav.write(File(out, f.name), Wav.Pcm.of(y, 2 * rate))
        }
    }
}
