package com.cinemora.app.core.data.sources

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory

/** One programme in a TV guide. Times are epoch milliseconds. */
data class Programme(val channel: String, val start: Long, val stop: Long, val title: String)

/** Now and next for one channel. */
data class NowNext(val now: Programme?, val next: Programme?)

/**
 * XMLTV TV guides, as named in a playlist's header. Only loaded when the user asks (they can be large),
 * read as a stream without holding the file in memory, and only the next few hours of the playlist's own
 * channels are kept.
 */
class Epg(private val http: OkHttpClient) {
    private val cache = HashMap<String, Pair<Long, Map<String, List<Programme>>>>()

    suspend fun load(url: String, channels: Set<String>, now: Long = System.currentTimeMillis()): Map<String, List<Programme>> {
        synchronized(cache) { cache[url]?.takeIf { now - it.first < 60 * 60_000 }?.let { return it.second } }
        val result = withContext(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("The TV guide server answered ${r.code}")
                    parse(r.body!!.byteStream(), channels, now)
                }
            } catch (e: IOException) {
                // The guide address may contain a login: never repeat it.
                throw SourceException(e.message?.takeIf { it.startsWith("The TV guide") } ?: "Couldn't load the TV guide")
            }
        }
        synchronized(cache) { cache[url] = now to result }
        return result
    }

    companion object {
        private const val WINDOW_MS = 6 * 60 * 60_000L

        /** Reads XMLTV (plain or gzipped); keeps programmes on [channels] that haven't ended and start within six hours. */
        fun parse(input: InputStream, channels: Set<String>, now: Long): Map<String, List<Programme>> {
            val buffered = BufferedInputStream(input)
            buffered.mark(2)
            val gz = buffered.read() == 0x1f && buffered.read() == 0x8b
            buffered.reset()
            val stream = if (gz) GZIPInputStream(buffered) else buffered
            val out = HashMap<String, MutableList<Programme>>()
            val handler = object : DefaultHandler() {
                var channel: String? = null; var start = 0L; var stop = 0L
                var inTitle = false; var title: String? = null
                val text = StringBuilder()
                override fun startElement(uri: String?, localName: String?, qName: String?, a: Attributes) {
                    when (qName ?: localName) {
                        "programme" -> {
                            channel = a.getValue("channel")?.takeIf { it in channels }
                            start = time(a.getValue("start")); stop = time(a.getValue("stop")); title = null
                        }
                        "title" -> if (channel != null && title == null) { inTitle = true; text.setLength(0) }
                    }
                }
                override fun characters(ch: CharArray, s: Int, l: Int) { if (inTitle) text.append(ch, s, l) }
                override fun endElement(uri: String?, localName: String?, qName: String?) {
                    when (qName ?: localName) {
                        "title" -> if (inTitle) { inTitle = false; title = text.toString().trim() }
                        "programme" -> {
                            val c = channel
                            if (c != null && title != null && stop > now && start < now + WINDOW_MS) out.getOrPut(c) { ArrayList() } += Programme(c, start, stop, title!!)
                            channel = null
                        }
                    }
                }
            }
            val f = SAXParserFactory.newInstance()
            runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
            runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            try {
                f.newSAXParser().parse(stream, handler)
            } catch (e: Exception) {
                throw SourceException("The TV guide wasn't readable")
            }
            return out.mapValues { (_, v) -> v.sortedBy { it.start } }
        }

        /** "20261205183000 +0530" → epoch ms. */
        fun time(v: String?): Long {
            if (v.isNullOrBlank()) return 0
            val t = v.trim()
            val fmt = if (t.length > 14) "yyyyMMddHHmmss Z" else "yyyyMMddHHmmss"
            return runCatching { SimpleDateFormat(fmt, Locale.US).apply { if (t.length <= 14) timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(t)!!.time }.getOrDefault(0)
        }

        fun nowNext(list: List<Programme>?, now: Long): NowNext {
            if (list.isNullOrEmpty()) return NowNext(null, null)
            val i = list.indexOfFirst { it.start <= now && it.stop > now }
            return if (i >= 0) NowNext(list[i], list.getOrNull(i + 1)) else NowNext(null, list.firstOrNull { it.start > now })
        }
    }
}
