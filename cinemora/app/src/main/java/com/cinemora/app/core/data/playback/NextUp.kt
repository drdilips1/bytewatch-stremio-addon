package com.cinemora.app.core.data.playback

import com.cinemora.app.core.model.Episode
import java.time.LocalDate

/** Works out which episode of a show to play next from its playback entries. */
object NextUp {
    data class Pick(val episode: Episode, val resume: Boolean)

    /** Viewing order: regular seasons in order; specials (season 0) aren't part of "next". */
    fun order(episodes: List<Episode>): List<Episode> =
        episodes.filter { it.season > 0 }.sortedWith(compareBy({ it.season }, { it.number }))

    fun watched(entries: List<PlaybackEntry>): Set<Pair<Int, Int>> = entries.filter { it.finished }.mapNotNull { it.episode }.toSet()

    /**
     * - Nothing watched: the first episode (or null when [requireStarted]).
     * - Last episode touched is part-way through: resume it.
     * - Otherwise: the first unwatched episode after it that has aired, or null when caught up.
     */
    fun pick(episodes: List<Episode>, entries: List<PlaybackEntry>, requireStarted: Boolean = false, today: LocalDate = LocalDate.now()): Pick? {
        val order = order(episodes).ifEmpty { return null }
        val latest = entries.filter { it.episode != null }.maxByOrNull { it.updatedAt }
            ?: return if (requireStarted) null else Pick(order.first(), resume = false)
        val (ls, le) = latest.episode!!
        val index = order.indexOfFirst { it.season == ls && it.number == le }
        if (!latest.finished && index >= 0) return Pick(order[index], resume = latest.positionMs > 30_000)
        val done = watched(entries)
        val next = order.drop(index + 1).firstOrNull { (it.season to it.number) !in done } ?: return null
        val aired = next.released?.let { runCatching { !LocalDate.parse(it.take(10)).isAfter(today) }.getOrDefault(true) } ?: true
        return if (aired) Pick(next, resume = false) else null
    }
}
