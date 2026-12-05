package com.cinemora.app.core.player

import com.cinemora.app.core.data.sources.PlaybackMarkers
import com.cinemora.app.core.data.sources.Segment
import com.cinemora.app.core.data.sources.SegmentKind

/** How many buttons the player shows under the timeline. */
enum class ControlMode(val label: String, val detail: String) {
    Simple("Simple", "Subtitles, audio, lock and tools"),
    Cinema("Cinema", "Adds speed, picture and picture-in-picture"),
    Power("Power", "Adds chapters, sleep timer and A-B repeat"),
    Expert("Expert", "Adds playback info and the stats overlay");

    companion object { fun parse(s: String?) = entries.firstOrNull { it.name == s } ?: Cinema }
}

/** A-B repeat: plays the stretch between two points over and over until cleared. */
class AbRepeat {
    var a: Long? = null; private set
    var b: Long? = null; private set
    val active get() = a != null && b != null

    /** First press sets A, second sets B (and starts the loop), third clears. Returns what happened. */
    fun press(positionMs: Long): String = when {
        a == null -> { a = positionMs; "A set" }
        b == null -> {
            val start = a!!
            if (positionMs - start < MIN_MS) "B must be at least 1 s after A"
            else { b = positionMs; "Repeating A-B" }
        }
        else -> { clear(); "A-B repeat off" }
    }

    fun setA(positionMs: Long) { a = positionMs; b?.let { if (it - positionMs < MIN_MS) b = null } }
    fun setB(positionMs: Long): Boolean { val s = a ?: return false; if (positionMs - s < MIN_MS) return false; b = positionMs; return true }
    fun clear() { a = null; b = null }

    /** Where to jump, if playback has run past B (or been moved before A by more than a moment). */
    fun loopTarget(positionMs: Long): Long? {
        val s = a ?: return null; val e = b ?: return null
        return if (positionMs >= e || positionMs < s - 2_000) s else null
    }

    companion object { const val MIN_MS = 1_000L }
}

/** Dream Timer: stops playback after a while, fading the sound out over the last seconds. */
class DreamTimer {
    /** Minutes, or [END_OF_VIDEO]; null is off. */
    var choice: Int? = null; private set
    private var endsAtElapsed = 0L

    fun set(minutes: Int?, nowElapsed: Long) {
        choice = minutes
        endsAtElapsed = if (minutes != null && minutes > 0) nowElapsed + minutes * 60_000L else 0L
    }

    /** Milliseconds left, taking the video's own end into account for [END_OF_VIDEO]. */
    fun remaining(nowElapsed: Long, videoLeftMs: Long, speed: Float = 1f): Long? = when (val c = choice) {
        null -> null
        END_OF_VIDEO -> if (videoLeftMs >= 0) (videoLeftMs / speed.coerceAtLeast(0.1f)).toLong() else null
        else -> (endsAtElapsed - nowElapsed).coerceAtLeast(0)
    }

    /** Volume multiplier: 1 until the last [FADE_MS], then down to 0. */
    fun volume(remainingMs: Long?): Float = when {
        remainingMs == null || choice == END_OF_VIDEO -> 1f
        remainingMs >= FADE_MS -> 1f
        else -> (remainingMs.toFloat() / FADE_MS).coerceIn(0f, 1f)
    }

    fun due(remainingMs: Long?) = choice != null && choice != END_OF_VIDEO && remainingMs != null && remainingMs <= 0

    companion object {
        const val END_OF_VIDEO = -1
        const val FADE_MS = 30_000L
        val choices = listOf(null, 15, 30, 45, 60, 90, END_OF_VIDEO)
        fun label(c: Int?) = when (c) { null -> "Off"; END_OF_VIDEO -> "End of video"; else -> "$c min" }
        fun clock(ms: Long): String { val s = (ms + 999) / 1000; return "%d:%02d".format(s / 60, s % 60) }
    }
}

object FrameStep {
    /** One frame, in microseconds, from the stream's frame rate (24 fps when it doesn't say). */
    fun frameUs(frameRate: Float): Long {
        val fps = frameRate.takeIf { it in 5f..240f } ?: 24f
        return (1_000_000.0 / fps).toLong()
    }
    /** Target for a step of [frames] (negative goes back), in ms; Media3 seeks in ms so the half-frame rounding lands inside the frame. */
    fun target(positionMs: Long, frames: Int, frameRate: Float, durationMs: Long): Long {
        val t = positionMs + frames * frameUs(frameRate) / 1000.0
        val max = if (durationMs > 0) durationMs - 1 else Long.MAX_VALUE
        return t.toLong().coerceIn(0, max)
    }
}

/** What the corner pill offers at this moment of an episode. */
sealed interface CornerAction {
    data class Skip(val segment: Segment) : CornerAction
    data object Next : CornerAction
}

object CornerLogic {
    /**
     * Credits with a next episode → "Next episode" (not "Skip credits"); other marked parts → their skip button;
     * no markers → "Next episode" near the end (90% in or the last 90 s).
     */
    fun at(markers: PlaybackMarkers, positionMs: Long, durationMs: Long, hasNext: Boolean): CornerAction? {
        val seg = markers.segmentAt(positionMs)
        if (seg != null) return if (seg.kind == SegmentKind.Credits && hasNext) CornerAction.Next else CornerAction.Skip(seg)
        if (!hasNext || durationMs <= 0) return null
        val creditsMarked = markers.segments.any { it.kind == SegmentKind.Credits }
        if (creditsMarked) {
            val credits = markers.segments.first { it.kind == SegmentKind.Credits }
            return if (positionMs >= credits.startMs) CornerAction.Next else null
        }
        return if (positionMs >= durationMs * 0.9 || durationMs - positionMs <= 90_000) CornerAction.Next else null
    }
}

object CornerSchedule {
    /**
     * How long until the corner pill could change, in real milliseconds; null when it never can (no markers and
     * no next episode), so the check can sleep instead of waking every second. While a pill shows: 1 s (countdown).
     */
    fun nextCheckIn(markers: PlaybackMarkers, positionMs: Long, durationMs: Long, hasNext: Boolean, speed: Float): Long? {
        if (markers.segments.isEmpty() && !hasNext) return null
        if (CornerLogic.at(markers, positionMs, durationMs, hasNext) != null) return 1_000
        val boundaries = buildList {
            markers.segments.forEach { add(it.startMs) }
            if (hasNext && durationMs > 0) {
                val credits = markers.segments.firstOrNull { it.kind == SegmentKind.Credits }
                add(credits?.startMs ?: minOf((durationMs * 0.9).toLong(), durationMs - 90_000))
            }
        }.filter { it > positionMs }
        val until = boundaries.minOrNull() ?: return 30_000
        return ((until - positionMs) / speed.coerceAtLeast(0.25f)).toLong().coerceIn(500, 30_000)
    }
}
