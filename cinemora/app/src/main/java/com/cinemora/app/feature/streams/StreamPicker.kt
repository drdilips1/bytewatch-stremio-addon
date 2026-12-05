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

    /**
     * Smooth playback first: a normal-sized 1080p file, then 720p, then a heavy 1080p (REMUX or over 20 GB,
     * 25–40 Mbps, which stutters on many connections), then 4K, heavy 4K last; unknown resolutions after.
     */
    fun tier(info: StreamInfo): Int {
        val gb = sizeGb(info.size)
        val heavy = info.source == "REMUX"
        return when (info.resolution) {
            "1080p" -> if (heavy || (gb != null && gb > 20)) 2 else 0
            "720p" -> 1
            "2160p" -> if (heavy || (gb != null && gb > 30)) 4 else 3
            else -> 5
        }
    }

    /** "4.2 GB" / "830 MB" → gigabytes. */
    fun sizeGb(size: String?): Double? {
        val m = Regex("([\\d.]+)\\s?(GB|MB)").find(size ?: return null) ?: return null
        val n = m.groupValues[1].toDoubleOrNull() ?: return null
        return if (m.groupValues[2] == "MB") n / 1024 else n
    }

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
            Candidate(Choice(s, info, instant), englishOk, tier(info), index)
        }

    /**
     * The ideal stream if one has arrived: instant, normal-sized 1080p (not REMUX), English. Taken straight away, in add-on order
     * (add-ons already sort their own lists by quality).
     */
    fun ideal(groups: List<AddonStreams>, cached: Set<String>?, debridConnected: Boolean, dv: Boolean): Choice? =
        candidates(groups, cached, debridConnected, dv).firstOrNull { it.choice.instant && it.res == 0 && it.englishOk }?.choice

    /**
     * Best of what has arrived, used once the short wait is over: instant before unknown, English before
     * other languages, then by [tier]: smooth 1080p, 720p, heavy 1080p, 4K, heavy 4K, others.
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

    /** "1080p · WEB-DL · 4.2 GB · TorBox", shown in the player so it's always clear what is playing. */
    fun describe(c: Choice): String = describe(c.info, c.stream.addonName)

    fun describe(info: StreamInfo, addonName: String): String = listOfNotNull(
        info.resolution?.let { if (it == "2160p") "4K" else it },
        info.source, info.size,
        info.debrid?.let { StreamInfo.debridName(it) } ?: addonName,
    ).joinToString(" · ")
}
