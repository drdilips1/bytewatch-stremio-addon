package com.hindiawaaz.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Turns a script into speech in a copied voice, sentence by sentence: hear it (each sentence plays as soon as
 * it is made), save it as M4A with SRT captions, share both. Sentences already made are kept on disk, so
 * saving after listening (or listening again) doesn't make them twice.
 */
object Studio {
    private const val RATE = HindiTts.RATE
    private const val GAP_MS = 450
    private const val PARAGRAPH_GAP_MS = 800
    const val FOLDER = "Hindi Awaaz"

    private val main = Handler(Looper.getMainLooper())

    /** What's happening, for the screen: null = idle. */
    @Volatile var status: String? = null
        private set
    @Volatile var busy = false
        private set
    @Volatile var playing = false
        private set
    /** One Listen or Save run; stopping it frees the screen at once, and its threads wind down on their own. */
    private class Job {
        @Volatile var stopped = false
    }

    @Volatile private var job: Job? = null

    /**
     * Called on the main thread as the voice reads: the word being said and its sentence, as [start, end) in the
     * script (follows what is heard: the speaker's play position, not what has been made).
     */
    var onWord: ((word: IntRange, sentence: IntRange) -> Unit)? = null

    /** A word on the playback timeline: from audio frame [frame] on, script range [word] in [sentence]. */
    private class Mark(val frame: Long, val word: IntRange, val sentence: IntRange)
    var listener: (() -> Unit)? = null

    /** The last saved audio and captions (internal copies, for sharing). */
    var lastSaved: List<File> = emptyList()
        private set

    private lateinit var appContext: Context

    private fun post(j: Job, msg: String?) = main.post {
        if (job !== j) return@post
        status = msg
        listener?.invoke()
        if (msg != null) PlaybackService.start(appContext, msg)
    }

    /** Where in the script the last sentence heard starts, so "from here" resumes there, even after the app was closed. */
    fun resumeOffset(context: Context) = context.getSharedPreferences("hindiawaaz", Context.MODE_PRIVATE).getInt("resume", 0)

    private fun remember(offset: Int) = appContext.getSharedPreferences("hindiawaaz", Context.MODE_PRIVATE).edit().putInt("resume", offset).apply()

    /** Ends run [j] on screen, unless a newer run has started since. */
    private fun done(j: Job, msg: String?) = main.post {
        if (job !== j) return@post
        job = null
        PlaybackService.stop(appContext)
        busy = false
        playing = false
        status = msg
        listener?.invoke()
    }

    // ---- Sentences already made, kept on disk as 16-bit PCM ----

    private fun pieceFile(context: Context, voiceId: String, sentence: String): File {
        val md = MessageDigest.getInstance("SHA-1").digest("v2|$voiceId|$sentence".toByteArray())
        val name = md.joinToString("") { "%02x".format(it) }
        return File(File(context.cacheDir, "pieces").apply { mkdirs() }, "$name.pcm")
    }

    private fun piece(context: Context, voiceId: String, sentence: String, j: Job): FloatArray {
        val f = pieceFile(context, voiceId, sentence)
        if (f.exists()) return Wav.Pcm(f.readBytes(), RATE).toFloats()
        val x = HindiTts.speak(voiceId, sentence) { j.stopped }
        val tmp = File(f.path + ".part")
        tmp.writeBytes(Wav.Pcm.of(x, RATE).bytes)
        tmp.renameTo(f)
        return x
    }

    /** Keeps the sentence cache under about 300 MB (oldest first). */
    private fun trimCache(context: Context) {
        val files = File(context.cacheDir, "pieces").listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total < 300L * 1024 * 1024) break
            total -= f.length()
            f.delete()
        }
    }

    private fun gap(s: HindiText.Sentence, speed: Float, rate: Int = RATE) = FloatArray((rate * (if (s.paragraphEnd) PARAGRAPH_GAP_MS else GAP_MS) / 1000 / speed).toInt())

    /** Stops Listen or Save right away: the screen is free at once; a sentence being made is abandoned mid-way. */
    fun stop() {
        val j = job ?: return
        j.stopped = true
        done(j, if (playing) null else "सहेजना रोका गया")
    }

    // ---- Listen ----

    private class Chunk(val sentence: HindiText.Sentence, val speech: FloatArray, val gap: FloatArray)

    /** Reads [script] aloud from sentence [from] (0 = the start). */
    fun listen(context: Context, voiceId: String, script: String, speed: Float, from: Int = 0, master: Boolean = true) {
        if (busy) return
        val sentences = HindiText.sentences(script)
        if (sentences.isEmpty()) return
        val app = context.applicationContext
        appContext = app
        val j = Job()
        job = j
        busy = true
        playing = true
        val start = from.coerceIn(0, sentences.lastIndex)
        post(j, "आवाज़ बन रही है…")
        var failure: String? = null
        val queue = LinkedBlockingQueue<Chunk>(4)
        val end = Chunk(sentences[0], FloatArray(0), FloatArray(0))
        // Studio quality plays at 48 kHz: its air lies above what 24 kHz can carry.
        val playRate = if (master) RATE * 2 else RATE
        fun offer(c: Chunk) {
            // Never blocks for good: gives up once stopped (a full queue used to hold Stop for up to a minute).
            while (!queue.offer(c, 200, TimeUnit.MILLISECONDS)) if (j.stopped) return
        }
        val maker = Thread {
            try {
                for (i in start until sentences.size) {
                    if (j.stopped) break
                    val s = sentences[i]
                    post(j, "वाक्य ${i + 1} / ${sentences.size}")
                    val x = Stretch.speed(piece(app, voiceId, s.shown, j), RATE, speed).let { if (master) Master.process(it, RATE) else it }
                    offer(Chunk(s, x, gap(s, speed, playRate)))
                }
            } catch (e: HindiTts.Cancelled) {
                // Stopped mid-sentence.
            } catch (e: Throwable) {
                // Any failure (also errors from the engine's native code) is shown, never a crash.
                failure = "आवाज़ नहीं बन पाई: ${e.message ?: e.javaClass.simpleName}"
                j.stopped = true
            } finally {
                queue.clear()
                queue.offer(end)
            }
        }
        Thread {
            val min = AudioTrack.getMinBufferSize(playRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(playRate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(min, playRate * 4 / 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            // Audio focus: another app's sound or a call pauses the voice (resumed after), a notification makes it
            // quieter for a moment, and another player taking over for good stops it. Without this a notification
            // sound cut the voice off.
            val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val paused = java.util.concurrent.atomic.AtomicBoolean(false)
            val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener { change ->
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS -> { j.stopped = true; done(j, null) }
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { paused.set(true); runCatching { track.pause() } }
                        AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> runCatching { track.setVolume(0.3f) }
                        AudioManager.AUDIOFOCUS_GAIN -> { runCatching { track.setVolume(1f); track.play() }; paused.set(false) }
                    }
                }
                .build()
            // The words on the playback timeline, and a ticker that highlights the one being heard.
            val marks = ArrayList<Mark>()
            var written = 0L
            var shown: Mark? = null
            val tick = object : Runnable {
                override fun run() {
                    if (job !== j || j.stopped) return
                    val head = runCatching { track.playbackHeadPosition.toLong() and 0xffffffffL }.getOrDefault(0L)
                    val now = synchronized(marks) { marks.lastOrNull { it.frame <= head } }
                    if (now != null && now !== shown) {
                        if (shown?.sentence != now.sentence) remember(now.sentence.first)
                        shown = now
                        onWord?.invoke(now.word, now.sentence)
                    }
                    main.postDelayed(this, 50)
                }
            }
            try {
                am.requestAudioFocus(focus)
                track.play()
                maker.start()
                main.post(tick)
                while (!j.stopped) {
                    val c = queue.poll(200, TimeUnit.MILLISECONDS) ?: continue
                    if (c === end) break
                    val range = c.sentence.start until c.sentence.start + c.sentence.shown.length
                    val words = HindiText.wordTimes(c.sentence, c.speech, playRate)
                    synchronized(marks) {
                        if (words.isEmpty()) marks += Mark(written, range, range)
                        for (w in words) marks += Mark(written + w.at, w.start until w.end, range)
                    }
                    val x = c.speech + c.gap
                    written += x.size
                    var pos = 0
                    while (pos < x.size && !j.stopped) {
                        if (paused.get()) { Thread.sleep(100); continue }
                        // Small writes, so Stop is heard within about 0.1 s.
                        val n = track.write(x, pos, minOf(playRate / 10, x.size - pos), AudioTrack.WRITE_BLOCKING)
                        if (n <= 0) break
                        pos += n
                    }
                }
                if (!j.stopped) {
                    Thread.sleep(400) // let the last sentence finish playing
                    remember(0) // heard to the end: "from here" starts over
                }
            } catch (e: Throwable) {
                failure = failure ?: "चलाने में गड़बड़: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                j.stopped = true
                am.abandonAudioFocusRequest(focus)
                runCatching { track.pause(); track.flush(); track.stop() }
                track.release()
                trimCache(app)
                done(j, failure)
            }
        }.start()
    }

    // ---- Save (M4A + SRT) ----

    fun save(context: Context, voiceId: String, script: String, title: String, speed: Float, master: Boolean, wav: Boolean) {
        if (busy) return
        val sentences = HindiText.sentences(script)
        if (sentences.isEmpty()) return
        // Mastered files are 48 kHz at 128 kbps, as podcast and video tools expect; the voice itself is made at 24 kHz.
        val outRate = if (master) RATE * 2 else RATE
        output(context, title, outRate, if (master) 128_000 else 64_000, wav) { app, j, out ->
            for ((i, s) in sentences.withIndex()) {
                if (j.stopped) throw HindiTts.Cancelled()
                post(j, "सहेजा जा रहा है: ${i * 100 / sentences.size}% (वाक्य ${i + 1} / ${sentences.size})")
                val x = Stretch.speed(piece(app, voiceId, s.shown, j), RATE, speed).let { if (master) Master.process(it, RATE) else it }
                out.speech(s.shown, x)
                out.put(gap(s, speed, outRate))
            }
        }
    }

    /**
     * Saves the user's own reading of the script ([Reading.Take]s in a raw recording): each sentence's last take,
     * cleaned (noise taken out, pauses tightened), at [speed], mastered if asked, with captions timed by the takes.
     */
    fun saveReading(context: Context, rec: Reading.Recording, sentences: List<HindiText.Sentence>, title: String, speed: Float, master: Boolean, wav: Boolean) {
        if (busy) return
        val rate = rec.rate
        output(context, title, rate, if (master) 128_000 else 96_000, wav) { _, j, out ->
            val takes = Reading.lastTakes(rec)
            val noise = Reading.noiseProfile(rec)
            for ((n, t) in takes.withIndex()) {
                if (j.stopped) throw HindiTts.Cancelled()
                post(j, "आपकी रिकॉर्डिंग सँवारी जा रही है: ${n * 100 / takes.size}% (वाक्य ${t.sentence + 1})")
                val s = sentences.getOrNull(t.sentence) ?: continue
                var x = Reading.speech(Reading.clean(rec.read(t.start, t.end), rate, noise), rate) ?: continue
                x = Stretch.speed(x, rate, speed)
                if (master) x = Master.recording(x, rate)
                out.speech(s.shown, x)
                out.put(gap(s, speed, rate))
            }
            if (out.cues.isEmpty()) error("रिकॉर्डिंग में कोई आवाज़ नहीं मिली")
        }
    }

    /** Where saved audio goes: an M4A (and a WAV if asked), with captions alongside. */
    class Out(val rate: Int, private val writer: AacWriter, private val wav: WavStream?) {
        var samples = 0L
            private set
        val cues = ArrayList<Captions.Cue>()

        fun put(x: FloatArray) {
            val bytes = Wav.Pcm.of(x, rate).bytes
            writer.writePcm(bytes, bytes.size)
            wav?.write(bytes)
            samples += x.size
        }

        /** [x] is [text] spoken: written, with captions for exactly its span. */
        fun speech(text: String, x: FloatArray) {
            val start = samples
            put(x)
            cues += Captions.cues(text, start * 1000 / rate, samples * 1000 / rate)
        }
    }

    private fun output(context: Context, title: String, rate: Int, bitRate: Int, wav: Boolean, fill: (Context, Job, Out) -> Unit) {
        val app = context.applicationContext
        appContext = app
        val j = Job()
        job = j
        busy = true
        post(j, "सहेजा जा रहा है…")
        Thread {
            try {
                val outDir = File(app.filesDir, "saved").apply { mkdirs() }
                outDir.listFiles()?.forEach { it.delete() }
                val safe = title.replace(Regex("""[\\/:*?"<>|\n]+"""), " ").trim().take(60).ifBlank { "Hindi Awaaz" }
                val audio = File(outDir, "$safe.m4a")
                val srt = File(outDir, "$safe.srt")
                val wavFile = File(outDir, "$safe.wav")
                val wavOut = if (wav) WavStream(wavFile, rate) else null
                lateinit var cues: List<Captions.Cue>
                ParcelFileDescriptor.open(audio, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE).use { pfd ->
                    val writer = AacWriter(pfd.fileDescriptor, rate, 1, bitRate)
                    try {
                        val out = Out(rate, writer, wavOut)
                        out.put(FloatArray(rate / 5))
                        fill(app, j, out)
                        cues = out.cues
                        writer.finish()
                        wavOut?.close()
                    } catch (e: Throwable) {
                        writer.release()
                        runCatching { wavOut?.close() }
                        throw e
                    }
                }
                srt.writeText(Captions.srt(cues))
                publish(app, audio, "audio/mp4")
                publish(app, srt, "application/x-subrip")
                if (wav) publish(app, wavFile, "audio/wav")
                main.post { lastSaved = listOfNotNull(audio, srt, wavFile.takeIf { wav }) }
                trimCache(app)
                done(j, "सहेजा गया: Downloads/$FOLDER/${audio.name}${if (wav) ", ${wavFile.name}" else ""} और ${srt.name}")
            } catch (e: Throwable) {
                done(j, if (j.stopped) "सहेजना रोका गया" else "सहेजा नहीं जा सका: ${e.message ?: e.javaClass.simpleName}")
            }
        }.start()
    }

    /** A copy of [file] in Downloads/Hindi Awaaz, where people look for saved files. */
    private fun publish(context: Context, file: File, mime: String) {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = cr.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return
            cr.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            return
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FOLDER).apply { mkdirs() }
        file.copyTo(File(dir, file.name), overwrite = true)
    }

    // ---- Share ----

    fun share(context: Context) {
        val files = lastSaved.filter { it.exists() }
        if (files.isEmpty()) return
        val uris = ArrayList<Uri>(files.map { FileProvider.getUriForFile(context, context.packageName + ".files", it) })
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "ऑडियो और कैप्शन भेजें"))
    }
}
