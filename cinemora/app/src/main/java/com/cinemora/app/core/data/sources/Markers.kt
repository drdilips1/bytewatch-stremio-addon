package com.cinemora.app.core.data.sources

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A part of an episode the server has marked. */
enum class SegmentKind(val skipLabel: String) { Intro("Skip intro"), Recap("Skip recap"), Credits("Skip credits"), Preview("Skip preview") }

data class Segment(val kind: SegmentKind, val startMs: Long, val endMs: Long)

data class Chapter(val startMs: Long, val title: String)

/** Everything a server knows about the timeline of one video. */
data class PlaybackMarkers(
    val segments: List<Segment> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val thumbnails: ThumbnailSource? = null,
) {
    val isEmpty get() = segments.isEmpty() && chapters.isEmpty() && thumbnails == null
    fun segmentAt(positionMs: Long): Segment? = segments.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs - 1500 }
    fun chapterAt(positionMs: Long): Chapter? = chapters.lastOrNull { it.startMs <= positionMs }
}

/** Sources whose servers mark the timeline: intro, recap and credits, chapters, and timeline thumbnails. */
interface MarkerProvider {
    fun ownsMarkers(key: String): Boolean
    suspend fun markers(key: String): PlaybackMarkers
}

/** Timeline preview pictures the server already made; nothing is generated on the phone. */
interface ThumbnailSource {
    suspend fun at(positionMs: Long): Bitmap?
}

/** Parsing of server answers, kept apart so it can be tested without a server. */
object MarkerParsing {
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull
    private fun JsonObject.i(k: String) = (this[k] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.arr(k: String) = (this[k] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    /** Jellyfin 10.10+ /MediaSegments: Intro, Recap, Outro (credits), Preview. Ticks are 100 ns. */
    fun jellyfinSegments(root: JsonObject): List<Segment> = root.arr("Items").mapNotNull { o ->
        val kind = when (o.s("Type")) { "Intro" -> SegmentKind.Intro; "Recap" -> SegmentKind.Recap; "Outro" -> SegmentKind.Credits; "Preview" -> SegmentKind.Preview; else -> null } ?: return@mapNotNull null
        val a = o.l("StartTicks") ?: return@mapNotNull null
        val b = o.l("EndTicks") ?: return@mapNotNull null
        if (b > a) Segment(kind, a / 10_000, b / 10_000) else null
    }

    /** Named chapters, and Emby-style IntroStart/IntroEnd/CreditsStart markers turned into segments. */
    fun jellyfinChapters(item: JsonObject): Pair<List<Chapter>, List<Segment>> {
        val all = item.arr("Chapters")
        val runtime = item.l("RunTimeTicks")?.div(10_000) ?: Long.MAX_VALUE
        val segs = buildList {
            val introStart = all.firstOrNull { it.s("MarkerType") == "IntroStart" }?.l("StartPositionTicks")
            val introEnd = all.firstOrNull { it.s("MarkerType") == "IntroEnd" }?.l("StartPositionTicks")
            if (introStart != null && introEnd != null && introEnd > introStart) add(Segment(SegmentKind.Intro, introStart / 10_000, introEnd / 10_000))
            all.firstOrNull { it.s("MarkerType") == "CreditsStart" }?.l("StartPositionTicks")?.let { add(Segment(SegmentKind.Credits, it / 10_000, runtime)) }
        }
        val chapters = all.filter { it.s("MarkerType").let { m -> m == null || m == "Chapter" } }
            .mapNotNull { c -> c.l("StartPositionTicks")?.let { Chapter(it / 10_000, c.s("Name")?.takeIf { n -> n.isNotBlank() } ?: "") } }
            .sortedBy { it.startMs }
            .mapIndexed { i, c -> if (c.title.isEmpty()) c.copy(title = "Chapter ${i + 1}") else c }
        // A single "Chapter 1" at 0 isn't worth showing.
        return (if (chapters.size >= 2) chapters else emptyList()) to segs
    }

    data class Trickplay(val mediaSourceId: String, val width: Int, val tileWidth: Int, val tileHeight: Int, val count: Int, val intervalMs: Int, val thumbWidth: Int, val thumbHeight: Int) {
        val perSheet get() = tileWidth * tileHeight
        /** Which picture shows [positionMs], which tile sheet holds it, and where in the sheet. */
        fun locate(positionMs: Long): Triple<Int, Int, Int>? {
            if (count <= 0 || intervalMs <= 0) return null
            val n = (positionMs / intervalMs).toInt().coerceIn(0, count - 1)
            val sheet = n / perSheet
            val inSheet = n % perSheet
            return Triple(sheet, inSheet % tileWidth, inSheet / tileWidth)
        }
    }

    /** Jellyfin 10.9+ item.Trickplay: { mediaSourceId: { "320": {...} } }; the width closest to 320 is used. */
    fun jellyfinTrickplay(item: JsonObject): Trickplay? {
        val bySource = item["Trickplay"] as? JsonObject ?: return null
        val (sourceId, widths) = bySource.entries.firstOrNull() ?: return null
        val w = (widths as? JsonObject)?.entries?.minByOrNull { kotlin.math.abs((it.key.toIntOrNull() ?: 0) - 320) } ?: return null
        val o = w.value as? JsonObject ?: return null
        return Trickplay(
            sourceId, w.key.toIntOrNull() ?: return null, o.i("TileWidth") ?: return null, o.i("TileHeight") ?: return null,
            o.i("ThumbnailCount") ?: return null, o.i("Interval") ?: return null, o.i("Width") ?: 320, o.i("Height") ?: 180,
        )
    }

    /** Plex metadata with includeMarkers=1&includeChapters=1. */
    fun plex(meta: JsonObject): Pair<List<Chapter>, List<Segment>> {
        val duration = meta.l("duration") ?: Long.MAX_VALUE
        val segs = meta.arr("Marker").mapNotNull { m ->
            val kind = when (m.s("type")) { "intro" -> SegmentKind.Intro; "credits" -> SegmentKind.Credits; else -> null } ?: return@mapNotNull null
            val a = m.l("startTimeOffset") ?: return@mapNotNull null
            val b = m.l("endTimeOffset") ?: duration
            if (b > a) Segment(kind, a, b) else null
        }
        val chapters = meta.arr("Chapter").mapNotNull { c -> c.l("startTimeOffset")?.let { Chapter(it, c.s("tag")?.takeIf { t -> t.isNotBlank() } ?: "Chapter ${(c.i("index") ?: 0)}") } }
            .sortedBy { it.startMs }
        return (if (chapters.size >= 2) chapters else emptyList()) to segs
    }

    /** Plex/Roku BIF index: (timestamp ms, byte offset) pairs, or null if this isn't a BIF file. */
    fun bifIndex(bytes: ByteArray): List<Pair<Long, Int>>? {
        val magic = byteArrayOf(0x89.toByte(), 0x42, 0x49, 0x46, 0x0d, 0x0a, 0x1a, 0x0a)
        if (bytes.size < 64 || !bytes.copyOfRange(0, 8).contentEquals(magic)) return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val count = b.getInt(12)
        val step = b.getInt(16).takeIf { it > 0 } ?: 1000
        val out = ArrayList<Pair<Long, Int>>(count)
        for (i in 0..count) {
            val p = 64 + i * 8
            if (p + 8 > bytes.size) break
            val ts = b.getInt(p).toLong() and 0xFFFFFFFFL
            val off = b.getInt(p + 4)
            if (ts == 0xFFFFFFFFL) { out.add(Long.MAX_VALUE to off); break }
            out.add(ts * step to off)
        }
        return out
    }
}

/** Jellyfin trickplay tile sheets: one picture is a tile in a grid image. Sheets are cached (a few). */
class TrickplayThumbnails(
    private val http: OkHttpClient,
    private val info: MarkerParsing.Trickplay,
    private val sheetUrl: (Int) -> String,
    private val headers: Map<String, String>,
) : ThumbnailSource {
    private val sheets = LruCache<Int, Bitmap>(4)
    private val lock = Mutex()

    override suspend fun at(positionMs: Long): Bitmap? {
        val (sheet, col, row) = info.locate(positionMs) ?: return null
        val img = lock.withLock { sheets.get(sheet) ?: fetch(sheet)?.also { sheets.put(sheet, it) } } ?: return null
        val w = img.width / info.tileWidth
        val h = img.height / info.tileHeight
        if (w <= 0 || h <= 0 || (col + 1) * w > img.width || (row + 1) * h > img.height) return null
        return Bitmap.createBitmap(img, col * w, row * h, w, h)
    }

    private suspend fun fetch(sheet: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(sheetUrl(sheet)).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
            http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.bytes()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } else null }
        }.getOrNull()
    }
}

/** Plex BIF file: downloaded once, the first time the timeline is dragged; pictures are JPEGs inside it. */
class BifThumbnails(private val http: OkHttpClient, private val url: String, private val headers: Map<String, String>) : ThumbnailSource {
    private var data: ByteArray? = null
    private var index: List<Pair<Long, Int>>? = null
    private var failed = false
    private val lock = Mutex()

    override suspend fun at(positionMs: Long): Bitmap? {
        lock.withLock {
            if (data == null && !failed) withContext(Dispatchers.IO) {
                val bytes = runCatching {
                    val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
                    http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
                }.getOrNull()
                val idx = bytes?.let { MarkerParsing.bifIndex(it) }
                if (bytes == null || idx == null) failed = true else { data = bytes; index = idx }
            }
        }
        val bytes = data ?: return null
        val idx = index ?: return null
        val i = idx.indexOfLast { it.first <= positionMs }.coerceAtLeast(0)
        if (i + 1 >= idx.size) return null
        val from = idx[i].second
        val to = idx[i + 1].second
        if (from < 0 || to <= from || to > bytes.size) return null
        return BitmapFactory.decodeByteArray(bytes, from, to - from)
    }
}
