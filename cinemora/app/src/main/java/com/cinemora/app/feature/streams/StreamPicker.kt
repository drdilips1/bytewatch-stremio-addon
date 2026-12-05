package com.cinemora.app.feature.streams

import com.cinemora.app.core.data.addons.AddonStream
import com.cinemora.app.core.data.addons.AddonStreams
import com.cinemora.app.core.data.addons.StreamInfo

/**
 * Chooses a stream for one-tap Play. Speed comes first: the first stream that is ready to play at once,
 * 1080p and English (or with no language named, which almost always means English) is taken the moment
 * it arrives, without waiting for slower add-ons. Language preferences don't apply here; they only order
 * the manual list.
 *
 * Never: cam or telesync copies, Dolby Vision–only files on phones that can't show them, YouTube or web links.
 */
object StreamPicker {
    data class Choice(val stream: AddonStream, val info: StreamInfo, val instant: Boolean)

    /** 1080p first, then 4K, then 720p; anything else last. */
    private val resolutionRank = mapOf("1080p" to 0, "2160p" to 1, "720p" to 2)

    private class Candidate(val choice: Choice, val englishOk: Boolean, val res: Int, val index: Int)

    private fun candidates(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean): List<Candidate> =
        groups.flatMap { it.streams }.withIndex().mapNotNull { (index, s) ->
            if (s.isAction || s.ytId != null || s.externalUrl != null) return@mapNotNull null
            val info = StreamInfo.parse(s.name, s.description, s.filename)
            if (info.source == "CAM" || info.source == "TS") return@mapNotNull null
            if (info.dvOnly && !dv) return@mapNotNull null
            val instant = when {
                s.url != null -> info.debrid == null || info.cached || !hasUncachedHint(s)
                s.infoHash != null && debridConnected -> cached?.contains(s.infoHash.lowercase()) == true
                else -> return@mapNotNull null
            }
            // A torrent the service can't report on (Real-Debrid, AllDebrid) is only used as a last resort.
            val unknown = s.url == null && cached == null && debridConnected
            if (!instant && !unknown) return@mapNotNull null
            val englishOk = info.languages.isEmpty() || "en" in info.languages || info.multiAudio
            Candidate(Choice(s, info, instant), englishOk, resolutionRank[info.resolution] ?: 3, index)
        }

    /**
     * The ideal stream if one has arrived: instant, 1080p, English. Taken straight away, in add-on order
     * (add-ons already sort their own lists by quality).
     */
    fun ideal(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean): Choice? =
        candidates(groups, cached, debridConnected, dv).firstOrNull { it.choice.instant && it.res == 0 && it.englishOk }?.choice

    /**
     * Best of what has arrived, used once the short wait is over: instant before unknown, English before
     * other languages, then 1080p, 4K, 720p, others.
     */
    fun best(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean): Choice? =
        candidates(groups, cached, debridConnected, dv).sortedWith(
            compareBy<Candidate>({ if (it.choice.instant) 0 else 1 }, { if (it.englishOk) 0 else 1 }, { it.res }, { it.index })
        ).firstOrNull()?.choice

    /** Debrid links from add-ons that say the file still has to be downloaded. */
    private fun hasUncachedHint(s: AddonStream): Boolean {
        val t = "${s.name} ${s.description}".lowercase()
        return "download" in t && "⚡" !in t && "instant" !in t && "cached" !in t
    }

    /** "1080p · TorBox", shown quietly in the player. */
    fun describe(c: Choice): String = listOfNotNull(
        c.info.resolution?.let { if (it == "2160p") "4K" else it },
        c.info.debrid?.let { StreamInfo.debridName(it) } ?: c.stream.addonName,
    ).joinToString(" · ")
}
