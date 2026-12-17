package com.hindiawaaz.app

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Copied voices: each is its sample (a cleaned-up 24 kHz WAV of about 10 seconds of Hindi speech) kept on
 * the phone. From Paper to Audio's MyVoices, without the ready-made English voices.
 */
object Voices {
    const val RATE = 24_000
    const val MIN_SECONDS = 4
    const val MAX_SECONDS = 32
    /** How much of the sample the engine hears: the model is made for about 10 seconds. */
    const val REFERENCE_SECONDS = 10

    /** Read aloud when recording: about 30 seconds of varied, natural Hindi (its best stretch is kept). */
    const val SCRIPT = "बरसात की वह शाम मुझे आज भी याद है। आसमान में काले बादल छाए थे, और ठंडी हवा पेड़ों की पत्तियों को हिला रही थी। " +
        "माँ ने रसोई से आवाज़ दी, \"बेटा, खिड़की बंद कर दो, वरना किताबें भीग जाएँगी!\" " +
        "मैं दौड़कर गया, पर बाहर का नज़ारा इतना सुंदर था कि मैं वहीं खड़ा रह गया। " +
        "सड़क पर बच्चे कागज़ की नावें चला रहे थे, और दूर कहीं से चाय और पकौड़ों की ख़ुशबू आ रही थी। " +
        "क्या आपको भी ऐसी शामें पसंद हैं?"

    data class Voice(val id: String, val name: String, val created: Long, val seconds: Float, val denoised: Boolean)

    /** A voice just made, with what may make its copy poor (empty = a good sample). */
    class Added(val voice: Voice, val problems: List<String>)

    class Ref(val samples: FloatArray, val sampleRate: Int)

    private lateinit var app: Context
    val appContext: Context get() = app
    private val cache = HashMap<String, Ref>()

    fun init(context: Context) {
        app = context.applicationContext
    }

    private val dir: File get() = File(app.filesDir, "voices").apply { mkdirs() }
    private val index: File get() = File(dir, "voices.json")

    fun list(): List<Voice> {
        if (!index.exists()) return emptyList()
        val arr = runCatching { JSONArray(index.readText()) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map {
            Voice(it.getString("id"), it.getString("name"), it.optLong("created"), it.optDouble("seconds", 0.0).toFloat(), it.optBoolean("dn", false))
        }.filter { File(dir, "${it.id}.wav").exists() }
    }

    fun get(id: String?) = list().firstOrNull { it.id == id }

    private fun save(voices: List<Voice>) {
        val arr = JSONArray()
        voices.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("created", it.created).put("seconds", it.seconds.toDouble()).put("dn", it.denoised)) }
        index.writeText(arr.toString())
    }

    fun rename(id: String, name: String) = save(list().map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }) else it })

    fun delete(id: String) {
        Brightness.forget(app, id)
        synchronized(cache) { cache.remove(id) }
        File(dir, "$id.wav").delete()
        save(list().filter { it.id != id })
    }

    fun file(id: String) = File(dir, "$id.wav")

    /** The sample as float samples, for the engine. */
    fun reference(id: String): Ref? = synchronized(cache) {
        cache[id] ?: run {
            val f = file(id)
            if (!f.exists()) return null
            val pcm = Wav.read(f)
            Ref(pcm.toFloats(), pcm.sampleRate).also { cache[id] = it }
        }
    }

    /** Stores a new voice from raw mono samples; throws with an explanation (in Hindi) when the recording is unusable. */
    fun add(name: String, samples: FloatArray, sampleRate: Int): Added {
        // The engine hears about 10 seconds: keep the best stretch of the clip (a little to spare for trimming).
        val raw = bestWindow(resample(samples, sampleRate, RATE), RATE, seconds = REFERENCE_SECONDS + 2)
        val speech = clean(raw).size / RATE.toFloat()
        if (speech < MIN_SECONDS) error("इस रिकॉर्डिंग में सिर्फ़ ${"%.0f".format(speech)} सेकंड बोली है। कम से कम $MIN_SECONDS सेकंड बोलें (10 से 30 सेकंड सबसे अच्छा)।")
        val ratio = Denoise.noiseRatio(raw)
        // Hiss in the sample is copied into every sentence; the noise remover dulls the voice a little, so only
        // noticeably noisy recordings go through it.
        val denoise = ratio > 0.05f
        val cleaned = if (denoise) Denoise.speech(app, raw, RATE) else Denoise.highPass(raw, RATE)
        // Only real hesitations (over 0.7 s) are shortened: the engine copies hesitation too.
        val clean = clean(tightenSilences(cleaned, RATE, maxMs = 700))
        val seconds = clean.size / RATE.toFloat()
        if (seconds < MIN_SECONDS) error("इस रिकॉर्डिंग में सिर्फ़ ${"%.0f".format(seconds)} सेकंड साफ़ बोली है। किसी शांत कमरे में फिर से रिकॉर्ड करें।")
        val id = java.util.UUID.randomUUID().toString().take(8)
        val tmp = File(dir, "$id.wav.part")
        Wav.write(tmp, Wav.Pcm.of(clean, RATE))
        if (!tmp.renameTo(file(id))) error("आवाज़ सहेजी नहीं जा सकी")
        val voice = Voice(id, name.trim().ifBlank { "मेरी आवाज़" }, System.currentTimeMillis(), seconds, denoise)
        save(list() + voice)
        return Added(voice, problems(raw, RATE, ratio, seconds))
    }

    /** What in a recording will make a poor copy, in plain words. */
    internal fun problems(x: FloatArray, rate: Int, noise: Float, seconds: Float): List<String> {
        val out = ArrayList<String>()
        if (noise > 0.12f) out += "पीछे बहुत शोर है (पंखा, ट्रैफ़िक, टीवी या गाना)"
        else if (noise > 0.05f) out += "पीछे थोड़ा शोर है"
        if (x.count { abs(it) > 0.98f } > x.size / 2000) out += "आवाज़ फट रही है: माइक से थोड़ा दूर रहें"
        val e = frames(x, rate)
        val v = voiced(e)
        val speech = e.filterIndexed { i, _ -> v[i] }
        if (speech.isNotEmpty() && speech.sorted()[speech.size / 2] < 0.02f) out += "आवाज़ बहुत धीमी है (पास आकर या ज़ोर से बोलें)"
        if (seconds < 8f) out += "सिर्फ़ ${"%.0f".format(seconds)} सेकंड साफ़ बोली (10 या ज़्यादा बेहतर है)"
        if (v.isNotEmpty() && v.count { it } < v.size * 0.45) out += "बीच में लंबे ठहराव हैं"
        return out
    }

    private fun frames(x: FloatArray, rate: Int): FloatArray {
        val frame = rate / 50
        return FloatArray(x.size / frame) { f ->
            var s = 0.0
            for (i in f * frame until (f + 1) * frame) s += x[i] * x[i]
            sqrt(s / frame).toFloat()
        }
    }

    private fun voiced(e: FloatArray): BooleanArray {
        if (e.isEmpty()) return BooleanArray(0)
        val loud = e.sorted()[(e.size * 0.9).toInt().coerceAtMost(e.size - 1)]
        val threshold = maxOf(loud * 0.08f, 0.003f)
        return BooleanArray(e.size) { e[it] > threshold }
    }

    /**
     * The best [seconds]-long stretch of a longer recording: mostly speech, no long gaps, and a clear difference
     * between speech and the quiet between words. Starts at a breath, not mid-word. Short clips come back whole.
     */
    internal fun bestWindow(x: FloatArray, rate: Int, seconds: Int): FloatArray {
        val win = seconds * 50
        val e = frames(x, rate)
        if (e.size <= win + 50) return x
        val v = voiced(e)
        val from = if (e.size > 60 * 50) 10 * 50 else 0
        var best = from
        var bestScore = -1.0
        var start = from
        while (start + win <= e.size) {
            var speech = 0
            var gap = 0
            var longest = 0
            var loudSum = 0.0
            var quietSum = 0.0
            var quietN = 0
            for (i in start until start + win) {
                if (v[i]) { speech++; loudSum += e[i]; gap = 0 } else { quietSum += e[i]; quietN++; gap++; longest = maxOf(longest, gap) }
            }
            val ratio = speech.toDouble() / win
            val contrast = if (speech == 0) 0.0 else {
                val loud = loudSum / speech
                val quiet = if (quietN == 0) loud * 0.05 else quietSum / quietN
                (loud / (quiet + 1e-5)).coerceAtMost(60.0) / 60.0
            }
            val score = minOf(ratio, 0.85) + 0.5 * contrast - if (longest > 75) 0.5 else 0.0
            if (score > bestScore) { bestScore = score; best = start }
            start += 50
        }
        val frame = rate / 50
        var run = 0
        var start0 = best
        for (f in best until minOf(e.size, best + 75)) {
            if (!v[f]) run++ else {
                if (run >= 5) { start0 = maxOf(best, f - 3); break }
                run = 0
            }
        }
        return x.copyOfRange(start0 * frame, minOf(x.size, (start0 + win) * frame))
    }

    /** Shortens every silence longer than [maxMs] to [maxMs]. */
    internal fun tightenSilences(x: FloatArray, rate: Int, maxMs: Int): FloatArray {
        val frame = rate / 50
        val v = voiced(frames(x, rate))
        val keep = maxMs / 20
        val out = FloatBuf()
        var run = 0
        for ((f, speech) in v.withIndex()) {
            run = if (speech) 0 else run + 1
            if (run <= keep) for (i in f * frame until (f + 1) * frame) out.add(x[i])
        }
        for (i in v.size * frame until x.size) out.add(x[i])
        return out.toArray()
    }

    /** Trims silence at both ends, caps the length and normalizes the loudness. */
    internal fun clean(x: FloatArray): FloatArray {
        val frame = RATE / 50
        val energies = (0 until x.size / frame).map { f ->
            var s = 0.0
            for (i in f * frame until (f + 1) * frame) s += x[i] * x[i]
            sqrt(s / frame)
        }
        if (energies.isEmpty()) return FloatArray(0)
        val loud = energies.sorted()[(energies.size * 0.9).toInt().coerceAtMost(energies.size - 1)]
        val threshold = maxOf(loud * 0.08, 0.003)
        val first = energies.indexOfFirst { it > threshold }
        val last = energies.indexOfLast { it > threshold }
        if (first < 0 || last <= first) return FloatArray(0)
        val start = ((first - 10).coerceAtLeast(0)) * frame
        val end = minOf(((last + 12) * frame), x.size, start + MAX_SECONDS * RATE)
        val out = x.copyOfRange(start, end)
        val peak = out.maxOf { abs(it) }.coerceAtLeast(1e-4f)
        val gain = (0.9f / peak).coerceAtMost(8f)
        for (i in out.indices) out[i] *= gain
        return out
    }

    fun resample(x: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || x.isEmpty()) return x
        val n = (x.size.toLong() * to / from).toInt()
        val ratio = from.toDouble() / to
        return FloatArray(n) { i ->
            val pos = i * ratio
            val j = pos.toInt().coerceAtMost(x.size - 1)
            val frac = (pos - j).toFloat()
            val next = x[(j + 1).coerceAtMost(x.size - 1)]
            x[j] + (next - x[j]) * frac
        }
    }

    /** Decodes an audio file (any format Android can read) to mono float samples. */
    fun decode(context: Context, uri: Uri, maxSeconds: Int = 150): Ref {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: run { extractor.release(); error("इस फ़ाइल में कोई आवाज़ नहीं मिली") }
        extractor.selectTrack(track)
        val format = extractor.getTrackFormat(track)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val out = FloatBuf()
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var idle = 0
        try {
            while (true) {
                if (!inputDone) {
                    val idx = codec.dequeueInputBuffer(10_000)
                    if (idx >= 0) {
                        val buf = codec.getInputBuffer(idx)!!
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(idx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val idx = codec.dequeueOutputBuffer(info, 10_000)
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (idx >= 0) {
                    val buf = codec.getOutputBuffer(idx)!!.order(ByteOrder.LITTLE_ENDIAN)
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    val shorts = buf.asShortBuffer()
                    while (shorts.remaining() >= channels) {
                        var sum = 0f
                        repeat(channels) { sum += shorts.get() / 32768f }
                        out.add(sum / channels)
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || out.size > maxSeconds * rate) break
                } else if (inputDone && idx == MediaCodec.INFO_TRY_AGAIN_LATER && out.size > 0) {
                    if (++idle > 50) break
                }
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            extractor.release()
        }
        return Ref(out.toArray(), rate)
    }
}

/** Records the microphone as mono 24 kHz samples. Needs the RECORD_AUDIO permission. */
class VoiceRecorder(private val maxSeconds: Int = Voices.MAX_SECONDS + 5, private val onLevel: (Float, Float) -> Unit) {
    @Volatile private var running = false
    private var thread: Thread? = null
    private val samples = FloatBuf()

    @SuppressLint("MissingPermission")
    fun start() {
        val rate = Voices.RATE
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, rate))
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            error("माइक्रोफ़ोन उपलब्ध नहीं है")
        }
        running = true
        rec.startRecording()
        thread = Thread {
            val buf = ShortArray(rate / 10)
            try {
                while (running) {
                    val n = rec.read(buf, 0, buf.size)
                    if (n <= 0) continue
                    var peak = 0f
                    synchronized(samples) {
                        for (i in 0 until n) {
                            val f = buf[i] / 32768f
                            samples.add(f)
                            peak = maxOf(peak, abs(f))
                        }
                    }
                    onLevel(peak, samples.size / rate.toFloat())
                    if (samples.size >= maxSeconds * rate) running = false
                }
            } finally {
                runCatching { rec.stop() }
                rec.release()
            }
        }.also { it.start() }
    }

    val isRunning get() = running

    fun stop(): FloatArray {
        running = false
        thread?.join(2000)
        return synchronized(samples) { samples.toArray() }
    }
}

/** A growable float array (no boxing, for minutes of audio samples). */
class FloatBuf {
    private var data = FloatArray(1 shl 16)
    var size = 0
        private set

    fun add(v: Float) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    fun add(v: FloatArray) {
        while (size + v.size > data.size) data = data.copyOf(data.size * 2)
        v.copyInto(data, size)
        size += v.size
    }

    fun toArray(): FloatArray = data.copyOf(size)
}
