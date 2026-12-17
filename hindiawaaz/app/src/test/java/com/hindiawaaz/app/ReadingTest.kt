package com.hindiawaaz.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

class ReadingTest {
    private val rate = 48000

    private fun write(file: File, x: FloatArray) = file.writeBytes(Wav.Pcm.of(x, rate).bytes)

    private fun noise(n: Int, level: Float, rnd: Random) = FloatArray(n) { i ->
        level * (rnd.nextFloat() * 2 - 1) + level * 0.5f * sin(2 * PI * 50 * i / rate).toFloat()
    }

    /** A "reading" from pieces: room tone first, a pause after each piece, taps [late] seconds after each piece starts. */
    private fun build(pieces: List<Pair<Int, FloatArray>>, late: Double, noiseLevel: Float): Triple<Reading.Recording, List<LongRange>, File> {
        val rnd = Random(7)
        val parts = ArrayList<FloatArray>()
        val truth = ArrayList<LongRange>()
        val starts = ArrayList<Pair<Int, Long>>()
        var at = 0L
        fun add(x: FloatArray) { parts += x; at += x.size }
        add(FloatArray((1.2 * rate).toInt()))
        for ((i, p) in pieces.withIndex()) {
            starts += p.first to (if (i == 0) (1.15 * rate).toLong() else at + (late * rate).toLong())
            truth += at until at + p.second.size
            add(p.second)
            add(FloatArray((0.5 * rate + rnd.nextInt(rate)).toInt()))
        }
        val all = FloatArray(at.toInt())
        var o = 0
        for (p in parts) { System.arraycopy(p, 0, all, o, p.size); o += p.size }
        val n = noise(all.size, noiseLevel, rnd)
        for (i in all.indices) all[i] += n[i]
        val f = File.createTempFile("reading", ".pcm").apply { deleteOnExit() }
        write(f, all)
        return Triple(Reading.Recording(f, rate, starts, all.size.toLong()), truth, f)
    }

    private fun tone(seconds: Double) = FloatArray((seconds * rate).toInt()) { i ->
        val t = i.toDouble() / rate
        (0.3 * (0.6 + 0.4 * sin(2 * PI * 4 * t)) * (sin(2 * PI * 140 * t) + 0.4 * sin(2 * PI * 2100 * t))).toFloat()
    }

    @Test fun takesSnapToPausesAndLastTakeWins() {
        val (rec, truth) = build(listOf(0 to tone(1.5), 1 to tone(0.6), 1 to tone(1.8), 2 to tone(1.2)), late = 0.25, noiseLevel = 0.003f)
        val takes = Reading.lastTakes(rec)
        assertEquals(listOf(0, 1, 2), takes.map { it.sentence })
        // Sentence 1's second take (the third piece) is kept, and no cut lands inside speech.
        val kept = listOf(truth[0], truth[2], truth[3])
        for ((t, r) in takes.zip(kept)) {
            assertTrue("start ${t.start} vs ${r.first}", t.start <= r.first && t.start > r.first - rate)
            assertTrue("end ${t.end} vs ${r.last}", t.end >= r.last)
        }
    }

    @Test fun cleaningLowersNoiseKeepsSpeech() {
        val (rec, truth) = build(listOf(0 to tone(1.5)), late = 0.0, noiseLevel = 0.01f)
        val noise = Reading.noiseProfile(rec)
        val x = rec.read(0, rec.total)
        val y = Reading.clean(x, rate, noise)
        fun rms(a: FloatArray, r: LongRange) = kotlin.math.sqrt(r.map { a[it.toInt()].toDouble().let { v -> v * v } }.average())
        val quiet = (truth[0].last + rate / 10)..(truth[0].last + rate / 3)
        val loud = (truth[0].first + rate / 4)..(truth[0].last - rate / 4)
        assertTrue("noise ${rms(y, quiet)} vs ${rms(x, quiet)}", rms(y, quiet) < rms(x, quiet) * 0.3)
        assertEquals(1.0, rms(y, loud) / rms(x, loud), 0.1)
    }

    /** Real speech (HA_READ_IN: 24 kHz WAVs) read with noise and late taps, through the app's pipeline, to HA_READ_OUT. */
    @Test fun realSpeech() {
        val dir = System.getenv("HA_READ_IN") ?: return
        val out = File(System.getenv("HA_READ_OUT") ?: return).apply { mkdirs() }
        val wavs = File(dir).listFiles { f -> f.name.endsWith(".wav") }!!.sorted()
        val voice = wavs.map { Master.upsample2(Wav.read(it).toFloats()) }
        // Sentence 1 is fluffed first (half of sentence 2), then read properly.
        val pieces = ArrayList<Pair<Int, FloatArray>>()
        for ((i, v) in voice.withIndex()) {
            if (i == 1) pieces += 1 to voice.last().copyOf(voice.last().size / 2)
            pieces += i to v
        }
        val (rec, truth, f) = build(pieces, late = 0.3, noiseLevel = 0.006f)
        println("TRUTH " + truth.joinToString { "%.2f-%.2f".format(it.first / 48000.0, it.last / 48000.0) })
        println("STARTS " + rec.starts.joinToString { "${it.first}@%.2f".format(it.second / 48000.0) })
        println("TAKES " + Reading.lastTakes(rec).joinToString { "${it.sentence}:%.2f-%.2f".format(it.start / 48000.0, it.end / 48000.0) })
        File(out, "raw_recording.wav").let { Wav.write(it, Wav.Pcm(f.readBytes(), rate)) }
        val noise = Reading.noiseProfile(rec)
        val result = ArrayList<Float>()
        val cleanOnly = ArrayList<Float>()
        for (t in Reading.lastTakes(rec)) {
            val c = Reading.clean(rec.read(t.start, t.end), rate, noise)
            val s = Reading.speech(c, rate) ?: continue
            val m = Master.recording(s, rate)
            println("TAKE ${t.sentence} (${wavs[t.sentence].name}): ${"%.2f".format(s.size / rate.toFloat())} s, ${"%.1f".format(Master.loudness(m, rate))} LUFS")
            cleanOnly += s.toList(); cleanOnly += FloatArray(rate * 45 / 100).toList()
            result += m.toList(); result += FloatArray(rate * 45 / 100).toList()
        }
        Wav.write(File(out, "cleaned.wav"), Wav.Pcm.of(cleanOnly.toFloatArray(), rate))
        Wav.write(File(out, "studio.wav"), Wav.Pcm.of(result.toFloatArray(), rate))
    }
}
