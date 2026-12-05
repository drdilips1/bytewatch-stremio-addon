package com.cinemora.app.core.player

import androidx.media3.common.PlaybackException
import androidx.media3.datasource.HttpDataSource
import kotlin.math.abs
import kotlin.math.roundToInt

/** Playback speed: presets, fine steps and labels. Media3 keeps the pitch natural at any speed. */
object Speed {
    val presets = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    const val MIN = 0.25f
    const val MAX = 3f
    const val STEP = 0.05f
    /** Held-down speed boost. */
    const val BOOST = 2f

    fun clamp(v: Float): Float = ((v / STEP).roundToInt() * STEP).coerceIn(MIN, MAX).let { (it * 100).roundToInt() / 100f }

    fun label(v: Float): String {
        val r = (v * 100).roundToInt() / 100f
        val tenths = (r * 100).roundToInt() % 10 == 0
        return (if (tenths) "%.1f×" else "%.2f×").format(java.util.Locale.US, r)
    }
}

/** Swipe-to-seek: a full-width swipe moves 90 seconds (or the whole video if shorter), never past either end. */
object SwipeSeek {
    const val FULL_WIDTH_MS = 90_000L

    fun offset(dxFraction: Float, durationMs: Long): Long {
        val span = if (durationMs in 1 until FULL_WIDTH_MS) durationMs else FULL_WIDTH_MS
        return (dxFraction * span).toLong()
    }

    fun target(startMs: Long, offsetMs: Long, durationMs: Long): Long {
        val t = startMs + offsetMs
        return if (durationMs > 0) t.coerceIn(0, durationMs) else t.coerceAtLeast(0)
    }

    /** "+0:45" / "−1:10". */
    fun label(offsetMs: Long): String {
        val s = abs(offsetMs) / 1000
        return (if (offsetMs < 0) "−" else "+") + "%d:%02d".format(s / 60, s % 60)
    }
}

/** The last few places visited in this video, newest first, so a complicated scene is one tap away. */
class SeekHistory(private val max: Int = 8) {
    private val list = ArrayDeque<Long>()
    val positions: List<Long> get() = list.toList()

    /** Remembers [fromMs] when a jump of at least 15 s leaves it; near-duplicates (within 5 s) are merged. */
    fun record(fromMs: Long, toMs: Long) {
        if (abs(toMs - fromMs) < 15_000 || fromMs < 0) return
        list.removeAll { abs(it - fromMs) < 5_000 }
        list.addFirst(fromMs)
        while (list.size > max) list.removeLast()
    }
}

/** How the picture fills the screen. */
enum class PictureMode(val label: String, val line: String) {
    Fit("Fit", "The whole picture"),
    Fill("Fill", "Fills the screen, trims edges"),
    Zoom("Zoom", "Enlarged a little"),
    Stretch("Stretch", "Stretched to the screen"),
    Wide("16:9", "Shown as 16:9"),
    Classic("4:3", "Shown as 4:3"),
    Original("Original size", "One video pixel per screen pixel"),
    Custom("Custom", "Your pinch and position");

    companion object {
        fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: Fit
        /** What the Fit button cycles through (Custom comes from pinching). */
        val cycle = listOf(Fit, Fill, Zoom, Stretch)
        const val ZOOM_SCALE = 1.25f
        const val MAX_SCALE = 4f
    }
}

/** A playback problem, worded for the user, with what can sensibly be offered. */
data class PlaybackProblem(
    val title: String,
    val message: String,
    /** Worth retrying by itself (the connection dropped). */
    val transient: Boolean = false,
    /** The link probably expired: fetching a fresh one from the source is likely to work. */
    val relink: Boolean = false,
)

object PlayerErrors {
    fun describe(e: PlaybackException): PlaybackProblem {
        val http = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (http != null) return forHttp(http.responseCode)
        return when (e.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                PlaybackProblem("Connection lost", "The stream stopped answering. Cinemora will keep trying while you're connected.", transient = true)
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                PlaybackProblem("File not found", "The file isn't there any more.", relink = true)
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                PlaybackProblem("No access", "Cinemora isn't allowed to read this file. Open it again from your files.")
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                PlaybackProblem("Can't read this file", "The file is damaged or in a format Cinemora can't open. Another source or another player may work.")
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                PlaybackProblem("This phone can't decode it", "The video or sound format is beyond this phone's decoders. A WEB-DL or 1080p version usually works; switching the decoder in Cinema Tools may help.")
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                PlaybackProblem("Sound problem", "The phone's audio output refused this sound format. Try another audio track.")
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW ->
                PlaybackProblem("Fell behind the live stream", "Rejoining at the live point.", transient = true)
            else -> PlaybackProblem("Can't play this", e.errorCodeName.removePrefix("ERROR_CODE_").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() })
        }
    }

    fun forHttp(code: Int): PlaybackProblem = when (code) {
        401 -> PlaybackProblem("Sign-in needed", "The server asks for a sign-in. Sign in again under Watch → Your sources.")
        403, 404, 410 -> PlaybackProblem("The link has expired", "The service no longer serves this link ($code). A fresh one can be fetched.", relink = true)
        429 -> PlaybackProblem("Too many requests", "The service is limiting requests. Wait a minute and try again.", transient = true)
        in 500..599 -> PlaybackProblem("The server had a problem", "It answered $code. Trying again in a moment may work.", transient = true)
        else -> PlaybackProblem("Can't play this", "The server answered $code.")
    }

    /** Wait before automatic retry [n] (0-based): 2, 4, 8, 16, 30 s; null when it's time to stop and ask. */
    fun retryDelayMs(n: Int): Long? = if (n >= 5) null else minOf(2_000L shl n, 30_000L)
}

/**
 * Holding the back or forward button: the target runs faster the longer it's held (2, then 6, then 18 seek steps a
 * second), and the player seeks once, on release, so a network stream isn't asked for dozens of positions.
 */
object HoldSeek {
    const val TICK_MS = 250L

    /** How far one tick moves after holding for [heldMs], with the user's seek step [stepMs]. */
    fun tick(heldMs: Long, stepMs: Long): Long = when {
        heldMs < 2_000 -> stepMs / 2
        heldMs < 5_000 -> stepMs * 3 / 2
        else -> stepMs * 9 / 2
    }
}

/**
 * Sync subtitles by ear: tap when a line is spoken and when its subtitle appears, in either order. The difference is
 * how far the subtitles move ([SubtitleDelay]: positive shows them later). Taps over 30 s apart aren't the same line.
 */
class SyncByEar {
    var speechMs: Long? = null; private set
    var subtitleMs: Long? = null; private set

    fun speech(positionMs: Long) { speechMs = positionMs }
    fun subtitle(positionMs: Long) { subtitleMs = positionMs }
    fun clear() { speechMs = null; subtitleMs = null }

    /** The change to the delay once both taps are in, or null (not both yet, or too far apart). */
    fun correctionMs(): Long? {
        val s = speechMs ?: return null
        val t = subtitleMs ?: return null
        return (s - t).takeIf { kotlin.math.abs(it) <= MAX_MS }
    }

    val bothTapped get() = speechMs != null && subtitleMs != null

    companion object { const val MAX_MS = 30_000L }
}
