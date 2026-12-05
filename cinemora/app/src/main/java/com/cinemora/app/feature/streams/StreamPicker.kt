package com.cinemora.app.feature.streams

import com.cinemora.app.core.data.addons.AddonStream
import com.cinemora.app.core.data.addons.AddonStreams
import com.cinemora.app.core.data.addons.StreamInfo

/**
 * Chooses a stream for one-tap Play: something that starts quickly, looks good and is in the
 * user's language. Returns null when nothing fits, so the user picks from the list instead.
 *
 * Order of importance:
 * 1. Starts now: a direct link, or a torrent the debrid service already has cached.
 * 2. Language: the preferred audio, else the dub; both together ranks a little higher.
 * 3. Quality: 1080p first, then 4K, then 720p (lower is left out).
 * Never: cam or telesync copies, Dolby Vision–only files on phones that can't show them, YouTube or web links.
 */
object StreamPicker {
    data class Choice(val stream: AddonStream, val info: StreamInfo, val instant: Boolean)

    private val resolutionRank = mapOf("1080p" to 0, "2160p" to 1, "720p" to 2)

    fun pick(
        groups: List<AddonStreams>,
        languages: List<String>,
        debridConnected: Boolean,
        cached: Set<String>?,
        deviceSupportsDolbyVision: Boolean,
    ): Choice? {
        val candidates = groups.flatMap { it.streams }.withIndex().mapNotNull { (index, s) ->
            if (s.isAction || s.ytId != null || s.externalUrl != null) return@mapNotNull null
            val info = StreamInfo.parse(s.name, s.description, s.filename)
            if (info.source == "CAM" || info.source == "TS") return@mapNotNull null
            if (info.dvOnly && !deviceSupportsDolbyVision) return@mapNotNull null
            val res = resolutionRank[info.resolution] ?: return@mapNotNull null
            val instant = when {
                s.url != null -> info.debrid == null || info.cached || !hasUncachedHint(s)
                s.infoHash != null && debridConnected -> cached?.contains(s.infoHash.lowercase()) == true || cached?.contains(s.infoHash) == true
                else -> return@mapNotNull null
            }
            // A torrent whose cache state is unknown (Real-Debrid can't say) is allowed, after everything known to be instant.
            val unknown = s.url == null && cached == null
            if (!instant && !unknown) return@mapNotNull null
            Triple(Choice(s, info, instant), doubleArrayOf(if (instant) 0.0 else 1.0, info.languageRank(languages), res.toDouble()), index)
        }
        return candidates.sortedWith(
            compareBy<Triple<Choice, DoubleArray, Int>>({ it.second[0] }, { it.second[1] }, { it.second[2] }, { it.third })
        ).firstOrNull()?.first
    }

    /** Debrid links from add-ons that say the file still has to be downloaded. */
    private fun hasUncachedHint(s: AddonStream): Boolean {
        val t = "${s.name} ${s.description}".lowercase()
        return "download" in t && "⚡" !in t && "instant" !in t && "cached" !in t
    }

    /** "1080p · TorBox · English + Hindi", for the note shown while it starts. */
    fun describe(c: Choice): String = listOfNotNull(
        c.info.resolution?.let { if (it == "2160p") "4K" else it },
        c.info.debrid?.let { StreamInfo.debridName(it) },
        c.info.languageLabel() ?: "English",
    ).joinToString(" · ")
}
