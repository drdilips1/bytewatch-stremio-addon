package com.hindiawaaz.app

import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig

/**
 * Speaks one sentence of Hindi in a copied voice with the Jugnu engine (sherpa-onnx). Calls are serialized;
 * the model stays loaded once used.
 */
object HindiTts {
    const val RATE = 24_000
    private val lock = Any()
    private var tts: OfflineTts? = null

    /** False on the rare phones (32-bit or x86) the bundled engine doesn't support. */
    val supported: Boolean by lazy {
        runCatching { Class.forName("com.k2fsa.sherpa.onnx.OfflineTts"); true }.getOrDefault(false)
    }

    private fun engine(): OfflineTts = tts ?: run {
        val p = EnginePack
        // Two threads: on phones more only busy-wait (Paper to Audio measured nearly five times the work on four, no faster).
        val model = OfflineTtsModelConfig(
            pocket = OfflineTtsPocketModelConfig(
                lmFlow = p.file("lm_flow.int8.onnx").path,
                lmMain = p.file("lm_main.int8.onnx").path,
                encoder = p.file("encoder.onnx").path,
                decoder = p.file("decoder.int8.onnx").path,
                textConditioner = p.file("text_conditioner.onnx").path,
                vocabJson = p.file("vocab.json").path,
                tokenScoresJson = p.file("token_scores.json").path,
            ),
            numThreads = 2,
        )
        OfflineTts(config = OfflineTtsConfig(model = model, silenceScale = 1f)).also { tts = it }
    }

    /** Loads the model ahead of time, so the first sentence starts sooner. */
    fun prepare() = synchronized(lock) { engine() }

    fun release() = synchronized(lock) { tts?.release(); tts = null }

    /** One fixed take of the voice for every sentence: the same person on every line. */
    private fun seedFor(voiceId: String) = (voiceId.hashCode() and 0x7fffffff) % 100_000 + 1

    /** Thrown when [speak] was stopped mid-sentence. */
    class Cancelled : Exception("रोका गया")

    /**
     * [sentence] (as written) spoken by copied voice [voiceId]: 24 kHz float samples. [cancelled] is asked as the
     * engine works (every few hundred ms of speech): true abandons the sentence with [Cancelled].
     */
    fun speak(voiceId: String, sentence: String, cancelled: () -> Boolean = { false }): FloatArray = synchronized(lock) {
        if (cancelled()) throw Cancelled()
        if (!EnginePack.isInstalled()) error("पहले हिंदी आवाज़ इंजन डाउनलोड करें")
        val ref = Voices.reference(voiceId) ?: error("यह आवाज़ हटा दी गई है")
        val spoken = HindiText.forEngine(sentence)
        if (spoken.isBlank()) return FloatArray(0)
        val tts = engine()
        // The sample must end on exactly 80 ms of silence, as the engine was trained, and is cut at the speaker's
        // last pause before the 10 s the model is made for, never mid-word.
        val room = Voices.REFERENCE_SECONDS * ref.sampleRate - ref.sampleRate / 10
        val lead = Sample.endOnPause(Sample.cutAtPause(ref.samples, ref.sampleRate, room), ref.sampleRate)
        val hears = (lead.size + ref.sampleRate - 1) / ref.sampleRate
        fun gen(seed: Int) = tts.generateWithConfigAndCallback(
            spoken,
            GenerationConfig(
                referenceAudio = lead,
                referenceSampleRate = ref.sampleRate,
                numSteps = 5,
                silenceScale = 1f,
                extra = mapOf(
                    "seed" to seed.toString(),
                    "max_reference_audio_len" to "$hears",
                    // The Hindi engine's makers use 0.3 (as in the samples tested).
                    "temperature" to "0.3",
                    "chunk_size" to "15",
                    // Stops a sentence whose end the model misses from running on as babble.
                    "max_frames" to maxFrames(spoken.trim()).toString(),
                    "frames_after_eos" to "2",
                ),
            ),
            CancelCheck(cancelled),
        ).also { if (cancelled()) throw Cancelled() }
        val seed = seedFor(voiceId)
        val first = gen(seed)
        // Far too long or short for its words means the model lost its way: one more take, keep the closer one.
        val best = if (plausible(first.samples.size.toDouble() / first.sampleRate, spoken.trim())) first
        else gen(seed + 7919).let { second ->
            val d1 = distance(first.samples.size.toDouble() / first.sampleRate, spoken.trim())
            val d2 = distance(second.samples.size.toDouble() / second.sampleRate, spoken.trim())
            if (d2 < d1) second else first
        }
        if (best.samples.isEmpty()) error("इंजन ने कोई आवाज़ नहीं बनाई")
        val cut = Sample.trimRunOn(best.samples, best.sampleRate, spoken.trim())
        // Yes/no questions end on a rise, which the engine doesn't make itself.
        val trimmed = if (Prosody.risesAtEnd(sentence)) Prosody.raiseEnd(cut, best.sampleRate) else cut
        val bright = Brightness.match(Voices.appContext, voiceId, ref.samples, trimmed, best.sampleRate)
        val out = Sample.dehiss(bright, best.sampleRate, lowPass = Voices.get(voiceId)?.denoised ?: true)
        if (best.sampleRate == RATE) out else Voices.resample(out, best.sampleRate, RATE)
    }

    // Room for a slow speaker plus a breath (12.5 frames a second).
    internal fun maxFrames(text: String) = (text.length * 1.15 + 15).toInt().coerceIn(25, 400)

    /** Seconds a sentence should take: the engine reads Hindi at about 16 characters a second. */
    private fun expected(text: String) = 0.3 + text.length / 16.0

    internal fun distance(seconds: Double, text: String) = kotlin.math.abs(kotlin.math.ln(seconds / expected(text)))

    internal fun plausible(seconds: Double, text: String): Boolean {
        val r = seconds / expected(text)
        return r in 0.55..1.8
    }
}

/**
 * The engine's progress callback: returning 0 stops the sentence being made. A named class, not a lambda: the
 * engine's native code looks for exactly `invoke(float[]): Integer`, which a Kotlin lambda doesn't have (1.2 crashed
 * on Listen because of that). Kept by name in proguard-rules.pro.
 */
class CancelCheck(private val cancelled: () -> Boolean) : (FloatArray) -> Int {
    override fun invoke(samples: FloatArray): Int = if (cancelled()) 0 else 1
}

/** Clean-up of the voice sample and of what the engine makes (from Paper to Audio's CloneCheck and RunOn). */
object Sample {
    fun cutAtPause(x: FloatArray, rate: Int, limit: Int): FloatArray {
        // A sample that fits is used whole, as before 6.9.14: on short home recordings (your own copied voices)
        // the cut could take away most of the sample, and the copy then skipped short first sentences.
        if (x.size <= limit) return x
        val frame = maxOf(1, rate / 50) // 20 ms
        val n = limit / frame
        if (n < 10) return x.copyOf(limit)
        val e = FloatArray(n) { f ->
            var s = 0.0
            for (i in f * frame until (f + 1) * frame) s += x[i] * x[i]
            kotlin.math.sqrt(s / frame).toFloat()
        }
        val loud = e.sorted()[(n * 0.9).toInt().coerceAtMost(n - 1)]
        val quiet = loud * 0.0316f // -30 dB
        val lo = maxOf(0, n - 8 * 50)
        var f = n - 1
        while (f >= lo) {
            if (e[f] < quiet) {
                var s = f
                while (s > lo && e[s - 1] < quiet) s--
                // At least 4 seconds of voice must stay.
                if (f - s + 1 >= 6 && s * frame >= 4 * rate) return x.copyOf((s + 3) * frame)
                f = s - 1
            } else f--
        }
        return x.copyOf(minOf(x.size, limit))
    }
    fun endOnPause(x: FloatArray, rate: Int): FloatArray {
        val frame = maxOf(1, rate / 50)
        val n = x.size / frame
        if (n == 0) return x
        val db = DoubleArray(n) { f ->
            var s = 0.0
            for (i in f * frame until (f + 1) * frame) s += x[i] * x[i]
            20 * kotlin.math.log10(kotlin.math.sqrt(s / frame) + 1e-12)
        }
        val max = db.max()
        val lastLoud = db.indices.last { db[it] > max - 35 }
        val end = (lastLoud + 1) * frame
        val out = x.copyOf(end + rate * 8 / 100)
        val fade = minOf(rate / 50, end)
        for (k in 0 until fade) out[end - fade + k] *= 1f - k.toFloat() / fade
        for (i in end until out.size) out[i] = 0f
        return out
    }
    fun dehiss(x: FloatArray, rate: Int, lowPass: Boolean = true): FloatArray {
        if (x.isEmpty()) return x
        // Above 7.5 kHz a copy learned from a 16 kHz (noise-removed) recording has only hiss.
        val y = if (lowPass && rate > 16_000) Denoise.lowPass(x, rate, 7_500.0) else x.copyOf()
        val frame = rate / 100 // 10 ms
        val n = y.size / frame
        if (n < 5) return y
        val rms = FloatArray(n) { f ->
            var s = 0.0
            for (i in f * frame until (f + 1) * frame) s += y[i] * y[i]
            kotlin.math.sqrt(s / frame).toFloat()
        }
        val loud = rms.sorted()[(n * 0.9).toInt().coerceAtMost(n - 1)]
        // Quiet moments (under 3% of the speech level) turned down to 30%; soft sounds like the "h"
        // in "hello" come just before louder ones, and the gate opens 80 ms ahead of those.
        val floor = loud * 0.03f
        val ahead = 8
        var g = 1f
        for (f in 0 until n) {
            val soon = (f until minOf(n, f + ahead + 1)).any { rms[it] >= floor }
            val target = if (soon) 1f else 0.3f
            // Smooth: open quickly for speech, close slowly.
            g = if (target > g) target else g + (target - g) * 0.2f
            for (i in f * frame until (f + 1) * frame) y[i] *= g
        }
        return y
    }

    fun trimRunOn(samples: FloatArray, rate: Int, text: String, pace: Double? = null): FloatArray {
        val seconds = samples.size.toDouble() / rate
        val expected: Double
        if (pace == null) {
            // Only clear run-ons: well past what even a slow reader (11 characters a second) needs.
            // Cutting sooner clipped the end of real sentences.
            expected = maxOf(1.5, text.length / 11.0)
            if (seconds <= expected * 1.5) return samples
        } else {
            // This voice's own usual pace is known: a sentence said over again (common on short lines)
            // stands out against it, while its normal ups and downs stay well inside.
            expected = maxOf(1.0, 0.3 + text.length / pace)
            if (seconds <= expected * 1.4 || seconds - expected < 0.8) return samples
        }
        val frame = rate / 20 // 50 ms
        // A repeat starts right where the sentence ends, so with the voice's pace known the search
        // starts a little before that.
        val from = (expected * (if (pace == null) 1.05 else 0.9) * rate).toInt() / frame
        val to = samples.size / frame
        if (to - from < 2) return samples
        val energy = DoubleArray(to) { f ->
            var e = 0.0
            for (i in f * frame until minOf(samples.size, (f + 1) * frame)) e += samples[i] * samples[i]
            e / frame
        }
        val speech = energy.sorted()[(energy.size * 0.7).toInt().coerceAtMost(energy.size - 1)]
        // The first real gap after the expected end, else the quietest moment there.
        val cut = (from until to).firstOrNull { f -> f + 1 < to && energy[f] < speech * 0.02 && energy[f + 1] < speech * 0.02 }
            ?: (from until to).minByOrNull { energy[it] }!!
        return samples.copyOf(cut * frame)
    }
}
