package com.cinemora.app.feature.streams

import com.cinemora.app.core.data.addons.AddonStream
import com.cinemora.app.core.data.addons.AddonStreams
import com.cinemora.app.core.data.addons.StreamInfo

/**
 * Chooses a stream for one-tap Play, in this order (the user's rule):
 *  1. TorBox, 1080p, 10 GB or less
 *  2. TorBox, 720p (10 GB or less)
 *  3. Real-Debrid, 1080p, 10 GB or less, not a WEB release (Real-Debrid blocks those)
 *  4. Real-Debrid, 720p, not WEB
 *  then the same for other services and plain links.
 * Never: REMUX, anything over 10 GB, 4K, cam or telesync copies, Dolby Vision–only files on phones that can't
 * show them, YouTube or web links. When nothing fits, the source list opens so the user chooses.
 * A TorBox 1080p stream that is ready at once is taken the moment it arrives; anything lower waits for the
 * short wait in [StreamsViewModel.autoPlay], in case a better one is on its way.
 */
object StreamPicker {
    data class Choice(val stream: AddonStream, val info: StreamInfo, val instant: Boolean)

    const val MAX_GB = 10.0

    /** "4.2 GB" / "830 MB" → gigabytes. */
    fun sizeGb(size: String?): Double? {
        val m = Regex("([\\d.]+)\\s?(GB|MB)").find(size ?: return null) ?: return null
        val n = m.groupValues[1].toDoubleOrNull() ?: return null
        return if (m.groupValues[2] == "MB") n / 1024 else n
    }

    /** Real-Debrid refuses WEB releases. */
    fun blockedOnRealDebrid(info: StreamInfo) = info.source == "WEB-DL" || info.source == "WEBRip" || info.source == "WEB"

    /** Which service will serve this stream: its tag, or for a torrent, the service that resolves torrents. */
    fun serviceOf(s: AddonStream, info: StreamInfo, torrentService: String?): String? =
        info.debrid ?: if (s.infoHash != null) torrentService else null

    /**
     * Place in the order above (lower is better), or null if one-tap Play must not pick it:
     * TorBox 1080p 0, TorBox 720p 1, Real-Debrid 1080p 2, Real-Debrid 720p 3, others 4 and 5.
     */
    fun rank(info: StreamInfo, service: String?): Int? {
        if (info.source == "REMUX") return null
        val gb = sizeGb(info.size)
        if (gb != null && gb > MAX_GB) return null
        val res = when (info.resolution) { "1080p" -> 0; "720p" -> 1; else -> return null }
        return when (service) {
            "TB" -> res
            "RD" -> if (blockedOnRealDebrid(info)) null else 2 + res
            else -> 4 + res
        }
    }

    private class Candidate(val choice: Choice, val englishOk: Boolean, val rank: Int, val sizeKnown: Boolean, val index: Int)

    private fun candidates(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String?): List<Candidate> =
        groups.flatMap { it.streams }.withIndex().mapNotNull { (index, s) ->
            if (s.isAction || s.ytId != null || s.externalUrl != null) return@mapNotNull null
            val info = s.info()
            if (info.source == "CAM" || info.source == "TS") return@mapNotNull null
            if (info.dvOnly && !dv) return@mapNotNull null
            val rank = rank(info, serviceOf(s, info, torrentService)) ?: return@mapNotNull null
            val instant = when {
                s.url != null -> info.debrid == null || info.cached || !hasUncachedHint(s)
                s.infoHash != null && debridConnected -> cached?.contains(s.infoHash.lowercase()) == true
                else -> return@mapNotNull null
            }
            // A torrent the service can't report on (Real-Debrid, AllDebrid) is only used as a last resort.
            val unknown = s.url == null && cached == null && debridConnected
            if (!instant && !unknown) return@mapNotNull null
            val englishOk = info.languages.isEmpty() || "en" in info.languages || info.multiAudio
            Candidate(Choice(s, info, instant), englishOk, rank, info.size != null, index)
        }

    /** Taken straight away: TorBox, 1080p, 10 GB or less, ready at once, English. */
    fun ideal(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String? = null): Choice? =
        candidates(groups, cached, debridConnected, dv, torrentService)
            .filter { it.choice.instant && it.rank == 0 && it.englishOk }
            .minWithOrNull(compareBy({ if (it.sizeKnown) 0 else 1 }, { it.index }))?.choice

    /**
     * Best of what has arrived, once the short wait is over: ready-at-once first, English first, then the
     * order above; within a step, streams with a known size first, then the add-ons' own order.
     */
    fun best(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean, torrentService: String? = null): Choice? =
        candidates(groups, cached, debridConnected, dv, torrentService).sortedWith(
            compareBy<Candidate>({ if (it.choice.instant) 0 else 1 }, { if (it.englishOk) 0 else 1 }, { it.rank }, { if (it.sizeKnown) 0 else 1 }, { it.index })
        ).firstOrNull()?.choice

    /** Debrid links from add-ons that say the file still has to be downloaded. */
    private fun hasUncachedHint(s: AddonStream): Boolean {
        val t = "${s.name} ${s.description}".lowercase()
        return "download" in t && "⚡" !in t && "instant" !in t && "cached" !in t
    }

    /** "1080p · WEB-DL · 4.2 GB · TorBox", shown in the player so it's always clear what is playing. */
    fun describe(c: Choice): String = describe(c.info, c.stream.addonName)

    fun describe(info: StreamInfo, addonName: String): String = listOfNotNull(
        info.resolution?.let { if (it == "2160p") "4K" else it },
        info.source, info.size,
        info.debrid?.let { StreamInfo.debridName(it) } ?: addonName,
    ).joinToString(" · ")
}
