package com.paper2audio.app

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.coroutines.coroutineContext

/**
 * Renders a whole document to one audio file in Downloads/Paper2Audio: MP3 for
 * the natural (Microsoft) voices, M4A (AAC) for the phone's own voices.
 */
object Exporter {
    var running = false
        private set
    var progress = 0
        private set
    var message: String? = null
        private set
    /** Bytes of audio written so far, and when saving started (for size and time estimates). */
    private var bytesOut = 0L
    private var startedAt = 0L

    /** Rough length (minutes) and size (MB) of the saved file, shown before saving. */
    fun estimate(doc: Doc, voiceId: String, speed: Float): Pair<Int, Int> {
        val minutes = (doc.words / (160f * speed)).toInt().coerceAtLeast(1)
        // 48 kbit/s MP3 for Microsoft voices, 64 kbit/s AAC otherwise.
        val kbps = if (voiceId.startsWith(Speaker.EDGE)) 48 else 64
        val mb = (minutes * 60L * kbps / 8 / 1000).toInt().coerceAtLeast(1)
        return minutes to mb
    }

    /** Audiobook export: which chapter file is being saved (0-based) of how many. */
    private var part = 0
    private var parts = 1
    private var partBytes = 0L
    /** Where files go (under Downloads) and the MP3 tags for the current file. */
    private var folder = "Paper2Audio"
    private var tags: Id3.Info? = null

    private fun overall(pct: Int) = (part * 100 + pct) / parts

    private fun progressMessage(pct: Int): String {
        val parts = mutableListOf(if (this.parts > 1) "Saving file ${part + 1} of ${this.parts}… $pct%" else "Saving… $pct%")
        if (bytesOut > 0) parts += "%.1f MB".format(bytesOut / 1_000_000.0)
        val elapsed = System.currentTimeMillis() - startedAt
        if (pct >= 2 && elapsed > 5_000) {
            val leftMin = (elapsed * (100 - pct) / pct / 60_000).toInt()
            parts += if (leftMin < 1) "under a minute left" else "about $leftMin min left"
        }
        return parts.joinToString(" · ")
    }
    var resultUri: Uri? = null
    /** The captions (SRT) saved with the last audio file, if any. */
    var captionsUri: Uri? = null
        private set

    /** The last file finished while saving several (chapters or parts): playable before the rest is done. */
    var lastFinished: Uri? = null
        private set
    var filesDone = 0
        private set
    val filesTotal get() = parts

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<() -> Unit>()
    private var job: Job? = null

    fun addListener(l: () -> Unit) {
        listeners += l
    }

    fun removeListener(l: () -> Unit) {
        listeners -= l
    }

    private fun update(block: () -> Unit) = main.post {
        block()
        listeners.forEach { it() }
    }

    /**
     * Saves [doc] as audio. With [perChapter], every chapter becomes its own file in a
     * folder named after the book (MP3s get title, author, track and cover tags), which
     * audiobook and music apps show as an album.
     */
    fun start(context: Context, doc: Doc, v: Voicing, speed: Float, perChapter: Boolean = false, split: Int = 1) {
        val voiceId = v.voiceId
        if (running) return
        val app = context.applicationContext
        running = true
        progress = 0
        lastFinished = null
        filesDone = 0
        part = 0
        parts = 1
        bytesOut = 0
        startedAt = System.currentTimeMillis()
        message = "Starting… (the first part takes a few seconds)"
        resultUri = null
        captionsUri = null
        skipped = 0
        listeners.forEach { it() }
        ReaderService.start(app)
        job = scope.launch {
            try {
                val item = Library.get(app, doc.key)
                val cover = runCatching { Library.thumb(app, doc.key).takeIf { it.exists() }?.readBytes() }.getOrNull()
                val author = item?.author ?: doc.author
                val safeBook = doc.title.replace(Regex("""[\\/:*?"<>|]+"""), "_").take(60).trim().ifBlank { "Audiobook" }
                val chapters = when {
                    perChapter && doc.chapters.size > 1 -> chapterDocs(doc)
                    split > 1 -> partDocs(doc, split)
                    else -> listOf(doc)
                }
                parts = chapters.size
                val base = Brand.folder(app)
                folder = if (chapters.size > 1) "$base/$safeBook" else base
                var result: Pair<Uri, String>? = null
                for ((i, d) in chapters.withIndex()) {
                    part = i
                    partBytes = bytesOut
                    tags = Id3.Info(
                        title = if (chapters.size > 1) d.title else doc.title,
                        artist = author,
                        album = doc.title,
                        track = if (chapters.size > 1) "${i + 1}/${chapters.size}" else null,
                        cover = cover,
                    )
                    result = exportOne(app, d, v, speed, voiceId)
                    val done = result.first
                    update {
                        lastFinished = done
                        filesDone = i + 1
                    }
                }
                val (uri, where) = result!!
                update {
                    resultUri = uri
                    message = "Saved to $where (in the Files app)" + (if (captionsUri != null) ", with captions (.srt)" else "") +
                        when (skipped) { 0 -> ""; 1 -> ". 1 line the voice couldn't read was left out"; else -> ". $skipped lines the voice couldn't read were left out" }
                }
            } catch (e: CancellationException) {
                update { message = "Cancelled" }
            } catch (e: Exception) {
                AppLog.e("Export", "Saving audio failed", e)
                update { message = "Saving failed: ${e.message ?: e.javaClass.simpleName}" }
            } finally {
                // Free the spare voice engine's memory.
                runCatching { LocalTts.releaseSpare() }
                update { running = false }
            }
        }
    }

    private suspend fun exportOne(app: Context, doc: Doc, v: Voicing, speed: Float, voiceId: String): Pair<Uri, String> {
        if (!Renderer.isStreamed(voiceId)) return export(app, doc, voiceId.removePrefix(Speaker.SYSTEM), speed)
        if (LocalTts.isLocal(voiceId) && doc.lang == null) doc.lang = Langs.of(doc)
        // The same pieces and voices as listening, so downloaded audio is reused (instant).
        val plan = Speaker.plan(doc)
        // MP3 pieces can simply be joined; a cast that mixes in on-device voices is re-encoded instead.
        return exportPieces(app, doc, plan, speed, mp3 = plan.all { it.second.voiceId.startsWith(Speaker.EDGE) })
    }

    /**
     * Saves [plan]'s pieces as one file. Online voices: the MP3 pieces joined (with tags).
     * On-device voices: trimmed pieces with natural pauses, encoded as AAC (M4A).
     */
    private suspend fun exportPieces(context: Context, doc: Doc, plan: List<Pair<String, Voicing>>, speed: Float, mp3: Boolean): Pair<Uri, String> {
        if (plan.isEmpty()) error("Nothing to read")
        val local = plan.any { LocalTts.isLocal(it.second.voiceId) }
        plan.map { it.second.voiceId }.distinct().forEach { id -> LocalTts.missing(id)?.let { error("Download the ${it.title} first") } }
        val out = createOutput(context, doc.title, if (mp3) "mp3" else "m4a", if (mp3) "audio/mpeg" else "audio/mp4")
        val cues = ArrayList<Captions.Cue>()
        var writer: AacWriter? = null
        var ok = false
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(out.pfd).buffered().use { os ->
                if (mp3) tags?.let { os.write(Id3.tag(it)) }
                coroutineScope {
                    // On-device: two engines side by side where the phone has the memory (the spare one never waits for listening).
                    val parallel = if (!local) 10 else if (LocalTts.hasSpare) 2 else 1
                    val inFlight = ArrayDeque<kotlinx.coroutines.Deferred<File?>>()
                    var next = 0
                    var done = 0
                    val pause = ShortArray(24000 * 280 / 1000)
                    var atMs = 0L
                    while (done < plan.size) {
                        while (inFlight.size < parallel && next < plan.size) {
                            val (text, v) = plan[next++]
                            val spare = local && LocalTts.hasSpare && (next % 2 == 0)
                            inFlight.addLast(async(Dispatchers.IO) { renderRetrying(context, v, speed, text, spare) })
                        }
                        val file = inFlight.removeFirst().await()
                        if (file == null) {
                            // The online voice gave nothing for this piece, again and again (a line it can't
                            // speak): skipped, so one piece doesn't cost the whole file.
                            skipped++
                            // Many in a row is the service refusing (too many requests), not odd lines: stop, clearly.
                            if (skipped > 3) error("The Microsoft voice stopped answering (too many requests in a short time?). Try again in a while, or save with an on-device voice")
                        } else if (mp3) {
                            file.inputStream().use { it.copyTo(os) }
                            bytesOut += file.length()
                            // Captions: the piece's length as the file holds it.
                            val ms = runCatching {
                                android.media.MediaMetadataRetriever().run {
                                    try { setDataSource(file.path); extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() } finally { release() }
                                }
                            }.getOrNull() ?: 0L
                            cues += Captions.cues(plan[done].first, atMs, atMs + ms)
                            atMs += ms
                        } else {
                            val pcm = withContext(Dispatchers.Default) { AudioDecode.load(file) }
                            val w = writer ?: AacWriter(out.pfd.fileDescriptor, pcm.sampleRate, 1).also { writer = it }
                            val resampled = if (pcm.sampleRate == w.sampleRate) pcm.samples else AudioStream.resample(pcm.samples, pcm.sampleRate, w.sampleRate)
                            // The file at the pace the listener hears: copied voices (and Supertonic) are made at
                            // their own pace and the player speeds or slows them; the file did not follow the
                            // speed setting (0.8x played slower but saved at the voice's own pace).
                            val boost = Renderer.playbackBoost(plan[done].second, speed)
                            val samples = if (kotlin.math.abs(boost - 1f) < 0.01f) resampled else withContext(Dispatchers.Default) {
                                val x = FloatArray(resampled.size) { resampled[it] / 32768f }
                                val y = Emotion.wsola(x, boost, w.sampleRate)
                                ShortArray(y.size) { (y[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                            }
                            w.writePcm(toBytes(samples), samples.size * 2)
                            val ms = samples.size * 1000L / w.sampleRate
                            cues += Captions.cues(plan[done].first, atMs, atMs + ms)
                            atMs += ms + pause.size * 1000L / w.sampleRate
                            w.writePcm(toBytes(pause), pause.size * 2)
                            bytesOut = partBytes + w.bytesWritten
                        }
                        done++
                        val pct = done * 100 / plan.size
                        if (overall(pct) != progress) {
                            update {
                                progress = overall(pct)
                                message = progressMessage(progress)
                            }
                        }
                    }
                }
                if (!mp3) (writer ?: error("No audio was produced")).finish()
            }
            ok = true
        } finally {
            if (!ok) runCatching { writer?.release() }
            runCatching { out.pfd.close() }
            if (ok) out.commit() else out.discard()
        }
        // Captions beside the audio (same name, .srt), for video editors and players.
        if (cues.isNotEmpty()) runCatching {
            val srt = createOutput(context, doc.title, "srt", "application/x-subrip")
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(srt.pfd).use { it.write(Captions.srt(cues).toByteArray()) }
                srt.commit()
                captionsUri = srt.uri
            } catch (e: Exception) {
                srt.discard()
                throw e
            }
        }.onFailure { AppLog.e("Export", "Captions not saved", it) }
        return out.uri to out.where
    }

    private fun toBytes(s: ShortArray): ByteArray {
        val b = ByteArray(s.size * 2)
        for (i in s.indices) {
            b[2 * i] = (s[i].toInt() and 0xff).toByte()
            b[2 * i + 1] = ((s[i].toInt() shr 8) and 0xff).toByte()
        }
        return b
    }

    /** Pieces skipped in the last file: the online voice returned no audio for them, however often asked. */
    private var skipped = 0

    /**
     * The piece's audio, retried on network errors. Null when the online voice keeps answering with no audio
     * for it (a line it can't speak, e.g. only symbols): the file is saved without that piece. Other
     * errors (no internet at all, a voice not downloaded) still stop the saving.
     */
    private suspend fun renderRetrying(context: Context, v: Voicing, speed: Float, text: String, spare: Boolean = false): File? {
        var wait = 2_000L
        repeat(3) {
            try {
                return Renderer.render(context, v, speed, text, spare)
            } catch (e: IOException) {
                delay(wait)
                wait *= 2
            }
        }
        return try {
            Renderer.render(context, v, speed, text, spare) // last try
        } catch (e: IOException) {
            if (e.message?.contains("no audio") == true) {
                AppLog.e("Export", "Skipped a piece the voice returned no audio for: ${text.take(80)}", e)
                null
            } else throw e
        }
    }

    /** One document per chapter (text before the first chapter joins it), titled "01 Chapter". */
    private fun chapterDocs(doc: Doc): List<Doc> {
        val starts = doc.chapters.map { it.start }.toMutableList()
        starts[0] = 0
        val width = doc.chapters.size.toString().length.coerceAtLeast(2)
        return doc.chapters.mapIndexed { i, ch ->
            val end = starts.getOrNull(i + 1) ?: doc.paragraphs.size
            val paras = doc.paragraphs.subList(starts[i], end)
            Doc("${(i + 1).toString().padStart(width, '0')} ${ch.title}".take(90), paras, emptyList(), doc.key, doc.author, pages = 0)
                .also { it.lang = doc.lang }
        }.filter { it.paragraphs.isNotEmpty() }
    }

    fun cancel() {
        job?.cancel()
    }

    private class Output(
        val uri: Uri,
        val pfd: ParcelFileDescriptor,
        val where: String,
        val commit: () -> Unit,
        val discard: () -> Unit,
    )

    private suspend fun export(context: Context, doc: Doc, voiceName: String?, speed: Float): Pair<Uri, String> {
        val waits = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
        val initDone = CompletableDeferred<Int>()
        val tts = withContext(Dispatchers.Main) { TextToSpeech(context) { initDone.complete(it) } }
        try {
            if (initDone.await() != TextToSpeech.SUCCESS) error("Text-to-speech engine unavailable")
            tts.setSpeechRate(speed)
            voiceName?.let { name -> tts.voices?.firstOrNull { it.name == name }?.let { tts.voice = it } }
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Unit
                override fun onDone(id: String) {
                    waits.remove(id)?.complete(true)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String) {
                    waits.remove(id)?.complete(false)
                }

                override fun onError(id: String, errorCode: Int) {
                    waits.remove(id)?.complete(false)
                }
            })

            val chunks = group(doc.paragraphs)
            val wav = File(context.cacheDir, "chunk.wav")
            val out = createOutput(context, doc.title, "m4a", "audio/mp4")
            var writer: AacWriter? = null
            var ok = false
            try {
                for ((i, text) in chunks.withIndex()) {
                    coroutineContext.ensureActive()
                    if (synth(tts, waits, text, wav, "c$i") || synth(tts, waits, text, wav, "r$i")) {
                        val info = WavInfo.read(wav)
                        val w = writer ?: AacWriter(out.pfd.fileDescriptor, info.sampleRate, info.channels)
                            .also { writer = it }
                        if (info.sampleRate != w.sampleRate || info.channels != w.channels) {
                            error("Voice changed audio format mid-way")
                        }
                        w.writePcm(wav, info)
                        bytesOut = partBytes + w.bytesWritten
                    }
                    val pct = (i + 1) * 100 / chunks.size
                    update {
                        progress = overall(pct)
                        message = progressMessage(progress)
                    }
                }
                (writer ?: error("No audio was produced")).finish()
                ok = true
            } finally {
                if (!ok) runCatching { writer?.release() }
                runCatching { out.pfd.close() }
                wav.delete()
                if (ok) out.commit() else out.discard()
            }
            return out.uri to out.where
        } finally {
            tts.shutdown()
        }
    }

    /** Fewer, larger requests are much faster than one per paragraph. */
    private fun group(paragraphs: List<String>, limit: Int = 3000): List<String> {
        val out = ArrayList<String>()
        val buf = StringBuilder()
        for (p in paragraphs) {
            if (buf.isNotEmpty() && buf.length + p.length + 2 > limit) {
                out += buf.toString()
                buf.setLength(0)
            }
            if (buf.isNotEmpty()) buf.append("\n\n")
            buf.append(p)
        }
        if (buf.isNotEmpty()) out += buf.toString()
        return out
    }

    private suspend fun synth(
        tts: TextToSpeech,
        waits: ConcurrentHashMap<String, CompletableDeferred<Boolean>>,
        text: String,
        file: File,
        id: String,
    ): Boolean {
        file.delete()
        val done = CompletableDeferred<Boolean>()
        waits[id] = done
        if (tts.synthesizeToFile(text, Bundle(), file, id) != TextToSpeech.SUCCESS) {
            waits.remove(id)
            return false
        }
        val ok = withTimeoutOrNull(10 * 60_000L) { done.await() } ?: false
        return ok && file.length() > 44
    }

    private fun createOutput(context: Context, title: String, ext: String, mime: String): Output {
        val safe = title.replace(Regex("""[\\/:*?"<>|]+"""), "_").take(80).ifBlank { "audio" }
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = context.contentResolver
            // In Downloads, where people look for saved files (music and audiobook apps find them there too).
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, "$safe.$ext")
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.TITLE, title)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = cr.insert(collection, values) ?: error("Could not create the audio file")
            val pfd = cr.openFileDescriptor(uri, "rw") ?: error("Could not open the audio file")
            return Output(
                uri, pfd, "Downloads/$folder",
                commit = {
                    cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
                },
                discard = { runCatching { cr.delete(uri, null, null) } },
            )
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), folder).apply { mkdirs() }
        val file = File(dir, "$safe.$ext")
        val pfd = ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE,
        )
        return Output(Uri.fromFile(file), pfd, file.absolutePath, commit = {}, discard = { file.delete() })
    }
}

/** Location of the PCM samples inside a WAV file written by the TTS engine. */
class WavInfo(val sampleRate: Int, val channels: Int, val dataOffset: Long, val dataSize: Long) {
    companion object {
        fun read(file: File): WavInfo {
            RandomAccessFile(file, "r").use { f ->
                fun int32(): Int = Integer.reverseBytes(f.readInt())
                fun int16(): Int = java.lang.Short.reverseBytes(f.readShort()).toInt() and 0xffff
                val tag = ByteArray(4)
                f.readFully(tag)
                if (String(tag, Charsets.US_ASCII) != "RIFF") error("Unexpected audio format from TTS engine")
                f.seek(12)
                var rate = 0
                var channels = 0
                var bits = 16
                while (f.filePointer + 8 <= f.length()) {
                    f.readFully(tag)
                    val id = String(tag, Charsets.US_ASCII)
                    val size = int32().toLong() and 0xffffffffL
                    val start = f.filePointer
                    when (id) {
                        "fmt " -> {
                            int16() // audio format
                            channels = int16()
                            rate = int32()
                            int32() // byte rate
                            int16() // block align
                            bits = int16()
                        }
                        "data" -> {
                            if (bits != 16) error("Unsupported ${bits}-bit audio from TTS engine")
                            // Some engines leave the size at 0 or 0xFFFFFFFF; trust the file length.
                            val real = f.length() - start
                            val dataSize = if (size == 0L || size > real) real else size
                            return WavInfo(rate, channels, start, dataSize)
                        }
                    }
                    f.seek(start + size + (size and 1))
                }
                error("Audio from TTS engine had no data")
            }
        }
    }
}

/** Streams 16-bit PCM into an AAC encoder and an MP4 container. */
class AacWriter(fd: FileDescriptor, val sampleRate: Int, val channels: Int) {
    /** Encoded bytes written to the file so far. */
    var bytesWritten = 0L
        private set
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val muxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var muxing = false
    private var samples = 0L

    init {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
    }

    fun writePcm(file: File, wav: WavInfo) {
        val bytes = ByteArray(8192)
        RandomAccessFile(file, "r").use { f ->
            f.seek(wav.dataOffset)
            var left = wav.dataSize
            while (left > 0) {
                val n = f.read(bytes, 0, minOf(bytes.size.toLong(), left).toInt())
                if (n <= 0) break
                feed(bytes, n)
                left -= n
            }
        }
    }

    fun writePcm(pcm: ByteArray, len: Int) = feed(pcm, len)

    private fun feed(pcm: ByteArray, len: Int) {
        var pos = 0
        while (len - pos >= 2) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                val buf = codec.getInputBuffer(idx)!!
                buf.clear()
                val n = minOf(buf.remaining(), len - pos) and 1.inv() // whole 16-bit samples
                buf.put(pcm, pos, n)
                codec.queueInputBuffer(idx, 0, n, samples * 1_000_000L / sampleRate, 0)
                samples += n / (2 * channels)
                pos += n
            }
            drain(false)
        }
    }

    private fun drain(endOfStream: Boolean) {
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, 10_000)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!endOfStream) return
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxing = true
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && muxing) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                        bytesWritten += info.size
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    fun finish() {
        while (true) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                codec.queueInputBuffer(idx, 0, 0, samples * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            drain(false)
        }
        drain(true)
        codec.stop()
        codec.release()
        muxer.stop()
        muxer.release()
    }

    fun release() {
        runCatching { codec.release() }
        runCatching { muxer.release() }
    }
}

/** Minimal ID3v2.3 tags (title, artist, album, track, cover) for saved MP3 files. */
object Id3 {
    class Info(val title: String, val artist: String?, val album: String?, val track: String?, val cover: ByteArray?)

    fun tag(info: Info): ByteArray {
        val frames = java.io.ByteArrayOutputStream()
        fun frame(id: String, body: ByteArray) {
            frames.write(id.toByteArray(Charsets.ISO_8859_1))
            frames.write(java.nio.ByteBuffer.allocate(4).putInt(body.size).array())
            frames.write(byteArrayOf(0, 0))
            frames.write(body)
        }
        // Text in UTF-16 with a byte order mark (encoding 1), which every player reads.
        fun text(id: String, value: String?) {
            if (value.isNullOrBlank()) return
            frame(id, byteArrayOf(1) + value.toByteArray(Charsets.UTF_16) + byteArrayOf(0, 0))
        }
        text("TIT2", info.title)
        text("TPE1", info.artist)
        text("TALB", info.album)
        text("TRCK", info.track)
        info.cover?.let { jpg ->
            frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 3, 0) + jpg)
        }
        val body = frames.toByteArray()
        val size = body.size
        // The tag size is "syncsafe": 7 bits per byte.
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
            ((size shr 21) and 0x7f).toByte(), ((size shr 14) and 0x7f).toByte(),
            ((size shr 7) and 0x7f).toByte(), (size and 0x7f).toByte(),
        )
        return header + body
    }
}

/**
 * The book in [n] parts of about the same length ("Title - Part 1 of 2"), split at a
 * chapter start near each cut when there is one, else between paragraphs.
 */
fun partDocs(doc: Doc, n: Int): List<Doc> {
    val words = doc.paragraphs.map { p -> p.count { it == ' ' } + 1 }
    val total = words.sum().coerceAtLeast(1)
    val cuts = ArrayList<Int>()
    var acc = 0
    var target = total / n
    for ((i, w) in words.withIndex()) {
        if (cuts.size < n - 1 && acc >= target && i > 0) {
            // Prefer a chapter start within the next tenth of the part.
            val slack = total / n / 10
            var j = i
            var a2 = acc
            while (j < words.size && a2 - acc <= slack && doc.chapters.none { it.start == j }) {
                a2 += words[j]
                j++
            }
            val cut = if (j < words.size && doc.chapters.any { it.start == j }) j else i
            if (cuts.isEmpty() || cut > cuts.last()) cuts += cut
            target += total / n
        }
        acc += w
    }
    val bounds = listOf(0) + cuts + listOf(doc.paragraphs.size)
    val count = bounds.size - 1
    return (0 until count).map { k ->
        val from = bounds[k]
        val to = bounds[k + 1]
        val chapters = doc.chapters.filter { it.start in from until to }.map { Chapter(it.title, it.start - from) }
        Doc("${doc.title} - Part ${k + 1} of $count".take(90), doc.paragraphs.subList(from, to), chapters, doc.key, doc.author, pages = 0)
            .also { it.lang = doc.lang }
    }.filter { it.paragraphs.isNotEmpty() }
}

