package com.cinemora.app.core.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import kotlin.math.roundToInt

/**
 * Playback Time Machine: where you were in the film after a stretch of *watching* (not of timeline).
 * Sampled every [stepMs] while playing; about an hour is kept.
 */
class WatchTrail(private val stepMs: Long = 5_000, private val max: Int = 720) {
    private val samples = ArrayDeque<Long>()
    val size get() = samples.size

    fun sample(positionMs: Long) {
        samples.addLast(positionMs)
        while (samples.size > max) samples.removeFirst()
    }

    /** Position [agoMs] of watching ago, or null if not watched that long yet. */
    fun ago(agoMs: Long): Long? {
        val i = samples.size - 1 - (agoMs / stepMs).toInt()
        return if (i >= 0 && agoMs > 0) samples.elementAt(i) else null
    }

    fun clear() = samples.clear()

    companion object { val STEPS = listOf(30_000L to "30 seconds ago", 60_000L to "1 minute ago", 300_000L to "5 minutes ago", 900_000L to "15 minutes ago") }
}

/** Bookmarks for one video: sorted, near-duplicates (within 3 s) merged, at most 50. */
object Bookmarks {
    fun add(list: List<Long>, positionMs: Long): List<Long> =
        (list.filter { kotlin.math.abs(it - positionMs) >= 3_000 } + positionMs).sorted().takeLast(50)
    fun encode(list: List<Long>) = list.joinToString(",")
    fun decode(s: String?): List<Long> = s?.split(',')?.mapNotNull { it.trim().toLongOrNull() }?.filter { it >= 0 }?.sorted().orEmpty()
}

/** Picture colour, −50…+50 each. Off by default; the GPU effect only runs while it is on and not neutral. */
data class ColorAdjust(val on: Boolean = false, val brightness: Int = 0, val contrast: Int = 0, val saturation: Int = 0) {
    val neutral get() = brightness == 0 && contrast == 0 && saturation == 0
    val active get() = on && !neutral
    /** Media3 Brightness and Contrast take −1…1; kept gentle (±0.25 and ±0.5) so the picture never falls apart. */
    val brightnessEffect get() = brightness / 200f
    val contrastEffect get() = contrast / 100f
    /** HslAdjustment saturation delta, −100…100. */
    val saturationEffect get() = saturation * 1.4f

    fun encode() = "${if (on) 1 else 0},$brightness,$contrast,$saturation"
    fun summary() = when {
        !on -> "Off"
        neutral -> "On · unchanged"
        else -> listOfNotNull(
            brightness.takeIf { it != 0 }?.let { "B ${sign(it)}" }, contrast.takeIf { it != 0 }?.let { "C ${sign(it)}" }, saturation.takeIf { it != 0 }?.let { "S ${sign(it)}" },
        ).joinToString(" · ")
    }

    companion object {
        private fun sign(v: Int) = if (v > 0) "+$v" else "$v"
        fun decode(s: String?): ColorAdjust {
            val p = s?.split(',')?.mapNotNull { it.toIntOrNull() } ?: return ColorAdjust()
            if (p.size != 4) return ColorAdjust()
            return ColorAdjust(p[0] == 1, p[1].coerceIn(-50, 50), p[2].coerceIn(-50, 50), p[3].coerceIn(-50, 50))
        }
        /** HDR and Dolby Vision would be mapped down to SDR by the effect pipeline, so colour is not offered for them. */
        fun supported(f: Format?): Boolean {
            if (f == null) return true
            if (f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION) return false
            val t = f.colorInfo?.colorTransfer
            return t != C.COLOR_TRANSFER_ST2084 && t != C.COLOR_TRANSFER_HLG
        }
    }
}

/** Wording for the playback info panel and the stats overlay. Never shows a link's path or query (they can hold keys). */
object Diagnostics {
    fun decoderKind(name: String?): String = when {
        name == null -> "unknown"
        name.contains("ffmpeg", true) -> "FFmpeg (software)"
        name.startsWith("OMX.google.") || name.startsWith("c2.android.") || name.contains(".sw.") -> "software"
        else -> "hardware"
    }

    fun bitrate(bps: Long): String = when {
        bps <= 0 -> "—"
        bps >= 1_000_000 -> "%.1f Mbps".format(bps / 1_000_000.0)
        else -> "${(bps / 1000.0).roundToInt()} kbps"
    }

    fun channels(n: Int): String = when (n) { 1 -> "mono"; 2 -> "stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> if (n > 0) "$n ch" else "—" }

    fun codec(mime: String?): String = when (mime) {
        MimeTypes.VIDEO_H265 -> "HEVC"; MimeTypes.VIDEO_H264 -> "H.264"; MimeTypes.VIDEO_AV1 -> "AV1"; MimeTypes.VIDEO_VP9 -> "VP9"
        MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"; MimeTypes.AUDIO_AAC -> "AAC"; MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3 -> "Dolby Digital Plus"; MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Atmos (DD+)"; MimeTypes.AUDIO_TRUEHD -> "TrueHD"
        MimeTypes.AUDIO_DTS -> "DTS"; MimeTypes.AUDIO_DTS_HD -> "DTS-HD"; MimeTypes.AUDIO_OPUS -> "Opus"; MimeTypes.AUDIO_FLAC -> "FLAC"
        MimeTypes.AUDIO_MPEG -> "MP3"; MimeTypes.AUDIO_RAW -> "PCM"
        null -> "—"
        else -> mime.substringAfter('/').uppercase()
    }

    fun hdr(f: Format?): String = when {
        f == null -> "—"
        f.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
        f.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
        else -> "SDR"
    }

    fun fps(f: Format?): String = f?.frameRate?.takeIf { it > 0 }?.let { if (it % 1f == 0f) "${it.toInt()} fps" else "%.3f fps".format(it) } ?: "—"

    fun host(uri: String): String = when {
        uri.startsWith("content:") || uri.startsWith("file:") || uri.startsWith("/") -> "this phone"
        else -> runCatching { java.net.URI(uri).host }.getOrNull() ?: "—"
    }

    /** Dropped frames as a share of shown frames: a quick "is this phone keeping up" check. */
    fun dropped(dropped: Int, rendered: Int): String {
        if (rendered <= 0) return if (dropped > 0) "$dropped" else "0"
        val pct = dropped * 100.0 / (dropped + rendered)
        return "$dropped of ${"%,d".format(dropped + rendered)} (%.1f%%)".format(pct)
    }
}
