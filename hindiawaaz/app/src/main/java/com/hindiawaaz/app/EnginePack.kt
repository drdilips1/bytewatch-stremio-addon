package com.hindiawaaz.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Hindi voice engine, Jugnu Pocket TTS Lite by altslate labs (CC BY 4.0), converted for sherpa-onnx:
 * a one-time download (about 115 MB, in parts, resumable), unpacked into app storage.
 */
object EnginePack {
    private const val FOLDER = "jugnu-pocket-tts-hi-lite-2026-10-14"
    private const val MIRROR = "https://github.com/drdilips1/bytewatch-stremio-addon/releases/download/p2a-voices"
    const val SIZE_MB = 115
    val REQUIRED = listOf(
        "lm_flow.int8.onnx", "lm_main.int8.onnx", "encoder.onnx", "decoder.int8.onnx",
        "text_conditioner.onnx", "vocab.json", "token_scores.json",
    )

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())

    @Volatile var installing = false
        private set
    @Volatile var progress = 0
        private set
    @Volatile var message: String? = null
        private set
    @Volatile private var cancelled = false

    /** Called on the main thread whenever [installing], [progress] or [message] change. */
    var listener: (() -> Unit)? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    val dir: File get() = File(app.filesDir, FOLDER)
    private val marker get() = File(dir, ".installed")
    private val zip get() = File(app.filesDir, "$FOLDER.zip.part")

    fun isInstalled() = marker.exists()
    fun file(name: String) = File(dir, name)

    fun install() {
        if (installing || isInstalled()) return
        installing = true
        cancelled = false
        post(0, "डाउनलोड शुरू हो रहा है…")
        Thread {
            try {
                val parts = parts()
                download(parts)
                unzip()
                post(100, "हिंदी आवाज़ इंजन तैयार है")
            } catch (e: Exception) {
                post(progress, if (cancelled) "डाउनलोड रोका गया (फिर से दबाएँ, वहीं से चलेगा)"
                else "डाउनलोड नहीं हो पाया: ${e.message ?: e.javaClass.simpleName}. फिर से कोशिश करें।")
            } finally {
                main.post { installing = false; listener?.invoke() }
            }
        }.start()
    }

    fun cancel() {
        cancelled = true
    }

    private fun post(pct: Int, msg: String) = main.post {
        progress = pct
        message = msg
        listener?.invoke()
    }

    private class Part(val name: String, val size: Long)

    private fun open(url: String, from: Long = 0): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            if (from > 0) setRequestProperty("Range", "bytes=$from-")
        }

    private fun parts(): List<Part> {
        val c = open("$MIRROR/$FOLDER.json")
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            val arr = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("parts")
            return (0 until arr.length()).map { arr.getJSONObject(it) }.map { Part(it.getString("name"), it.getLong("size")) }
        } finally {
            c.disconnect()
        }
    }

    /** The parts one after another into one file, resuming where an earlier attempt stopped. */
    private fun download(parts: List<Part>) {
        val total = parts.sumOf { it.size }
        var have = if (zip.exists()) zip.length() else 0L
        if (have > total) { zip.delete(); have = 0 }
        var shown = 0L
        RandomAccessFile(zip, "rw").use { out ->
            var partStart = 0L
            for (part in parts) {
                val partEnd = partStart + part.size
                if (have >= partEnd) { partStart = partEnd; continue }
                val offset = have - partStart
                val c = open("$MIRROR/${part.name}", offset)
                try {
                    val code = c.responseCode
                    if (code !in 200..299) throw IOException("HTTP $code")
                    if (offset > 0 && code != 206) have = partStart
                    out.seek(have)
                    val buf = ByteArray(256 * 1024)
                    c.inputStream.use { input ->
                        while (true) {
                            if (cancelled) throw IOException("cancelled")
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            have += n
                            val now = System.currentTimeMillis()
                            if (now - shown > 300) {
                                shown = now
                                post((have * 95 / total).toInt(), "हिंदी आवाज़ इंजन डाउनलोड: ${have / 1_000_000} / ${total / 1_000_000} MB")
                            }
                        }
                    }
                } finally {
                    c.disconnect()
                }
                if (have < partEnd) throw IOException("कनेक्शन टूट गया")
                partStart = partEnd
            }
        }
    }

    private fun unzip() {
        post(96, "इंजन खोला जा रहा है…")
        dir.deleteRecursively()
        dir.mkdirs()
        java.util.zip.ZipFile(zip).use { z ->
            for (entry in z.entries()) {
                val rel = entry.name.removePrefix("./")
                if (rel.isEmpty() || rel.split('/').any { it == ".." }) continue
                val target = File(dir, rel)
                if (entry.isDirectory) { target.mkdirs(); continue }
                target.parentFile?.mkdirs()
                z.getInputStream(entry).use { input -> target.outputStream().buffered(1 shl 20).use { input.copyTo(it, 1 shl 20) } }
            }
        }
        for (name in REQUIRED) if (!File(dir, name).exists()) {
            zip.delete()
            throw IOException("डाउनलोड अधूरा था ($name)")
        }
        marker.createNewFile()
        zip.delete()
    }
}
