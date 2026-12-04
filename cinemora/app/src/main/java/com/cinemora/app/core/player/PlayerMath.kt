package com.cinemora.app.core.player

import androidx.media3.common.MimeTypes

/** Small pure helpers for the player, kept apart so they can be unit-tested. */
object PlayerMath {
    /** Where a relative seek lands, kept inside the video (duration <= 0 means unknown/live). */
    fun seekTarget(position: Long, deltaMs: Long, duration: Long): Long {
        val target = (position + deltaMs).coerceAtLeast(0)
        return if (duration > 0) target.coerceAtMost(duration - 500).coerceAtLeast(0) else target
    }

    /** Subtitle MIME type from a file name or URL path, or null if the player can't read it. */
    fun subtitleMime(name: String): String? {
        val n = name.substringBefore('?').lowercase()
        return when {
            n.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            n.endsWith(".vtt") || n.endsWith(".webvtt") -> MimeTypes.TEXT_VTT
            n.endsWith(".ass") || n.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            n.endsWith(".ttml") || n.endsWith(".dfxp") || n.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> null
        }
    }

    /** Label for an accumulated double-tap seek, e.g. "+30 s" or "−10 s". */
    fun seekLabel(totalMs: Long): String = (if (totalMs < 0) "−" else "+") + "${kotlin.math.abs(totalMs) / 1000} s"
}
