package com.cinemora.app.core.data.addons

/** What a badge describes; the UI picks a colour per kind. */
enum class BadgeKind { Resolution, Hdr, DolbyVision, Codec, Audio, Source, Service, Size, Cached, Warning, Info }

data class Badge(val text: String, val kind: BadgeKind)

/**
 * Facts read from a stream's name, description and file name (add-ons put them there in free text).
 * Used for the card heading and badges, and to warn about files this phone may not play well.
 */
data class StreamInfo(
    val resolution: String?,
    val dolbyVision: Boolean,
    /** Blu-ray style dual-layer Dolby Vision (profile 7): plays as its HDR10 base layer on phones. */
    val dvProfile7: Boolean,
    /** Dolby Vision without an HDR10 fallback (profile 5): colours are wrong without a DV decoder. */
    val dvOnly: Boolean,
    val hdr: String?,
    val codec: String?,
    val audio: List<String>,
    val channels: String?,
    val source: String?,
    val service: String?,
    val size: String?,
    /** Debrid service tag in the name, e.g. "TB", "RD". */
    val debrid: String?,
    val cached: Boolean,
) {
    fun badges(deviceSupportsDolbyVision: Boolean): List<Badge> = buildList {
        service?.let { add(Badge(it, BadgeKind.Service)) }
        resolution?.let { add(Badge(if (it == "2160p") "4K" else it, BadgeKind.Resolution)) }
        source?.let { add(Badge(it, BadgeKind.Source)) }
        if (dolbyVision) add(Badge(if (dvProfile7) "DV P7" else "Dolby Vision", BadgeKind.DolbyVision))
        hdr?.let { add(Badge(it, BadgeKind.Hdr)) }
        codec?.let { add(Badge(it, BadgeKind.Codec)) }
        audio.forEach { add(Badge(it, BadgeKind.Audio)) }
        channels?.let { add(Badge(it, BadgeKind.Audio)) }
        this@StreamInfo.size?.let { add(Badge(it, BadgeKind.Size)) }
        when {
            dvProfile7 -> add(Badge("Plays as HDR10", BadgeKind.Info))
            dvOnly && !deviceSupportsDolbyVision -> add(Badge("DV only · colours may be off", BadgeKind.Warning))
        }
        if (source == "CAM" || source == "TS") add(Badge("Low quality", BadgeKind.Warning))
    }

    companion object {
        private fun has(text: String, re: String) = Regex(re, RegexOption.IGNORE_CASE).containsMatchIn(text)
        private const val B = "(?<![a-z0-9])" // word boundary that also treats . _ - as separators
        private const val E = "(?![a-z0-9])"

        fun parse(name: String?, description: String?, filename: String? = null): StreamInfo {
            val t = listOfNotNull(name, description, filename).joinToString(" ")
            val resolution = when {
                has(t, "${B}(2160p|4k|uhd)$E") -> "2160p"
                has(t, "${B}1440p$E") -> "1440p"
                has(t, "${B}1080p$E") -> "1080p"
                has(t, "${B}720p$E") -> "720p"
                has(t, "${B}(480p|576p|sd)$E") -> "480p"
                else -> null
            }
            val remux = has(t, "${B}remux$E")
            val bluray = has(t, "${B}(blu-?ray|bd-?rip|br-?rip|bdremux|uhd[ ._-]?bluray)$E")
            val dv = has(t, "${B}(dv|dovi|dolby[ ._-]?vision|dv[ ._-]?p[578])$E")
            val hdr10plus = has(t, "${B}(hdr10\\+|hdr10p|hdr10plus|hdr10\\.plus)$E")
            val hdr10 = hdr10plus || has(t, "${B}(hdr10|hdr)$E")
            val hlg = has(t, "${B}hlg$E")
            val explicitP7 = has(t, "${B}(dv[ ._-]?p7|p7|profile[ ._-]?7|fel|mel)$E")
            val explicitP5 = has(t, "${B}(dv[ ._-]?p5|profile[ ._-]?5)$E")
            // UHD Blu-ray remuxes with DV are dual-layer profile 7; DV with no HDR10 layer named is likely profile 5.
            val p7 = dv && (explicitP7 || (remux && bluray) || (remux && has(t, "${B}uhd$E")))
            val p5 = dv && !p7 && (explicitP5 || (!hdr10 && !hlg && !remux))
            val codec = when {
                has(t, "${B}(hevc|h[ ._]?265|x265)$E") -> "HEVC"
                has(t, "${B}av1$E") -> "AV1"
                has(t, "${B}(avc|h[ ._]?264|x264)$E") -> "AVC"
                has(t, "${B}(vp9)$E") -> "VP9"
                else -> null
            }
            val audio = buildList {
                if (has(t, "${B}atmos$E")) add("Atmos")
                when {
                    has(t, "${B}truehd$E") -> add("TrueHD")
                    has(t, "${B}(dts[ ._-]?hd[ ._-]?ma|dts[ ._-]?x|dts[ ._-]?hd)$E") -> add("DTS-HD")
                    has(t, "${B}dts$E") -> add("DTS")
                    has(t, "${B}(ddp|dd\\+|e-?ac-?3|dolby digital plus)") -> add("DD+")
                    has(t, "${B}(dd|ac-?3|dolby digital)$E") -> add("DD")
                    has(t, "${B}aac$E") -> add("AAC")
                    has(t, "${B}(flac)$E") -> add("FLAC")
                    has(t, "${B}(opus)$E") -> add("Opus")
                }
            }
            val channels = Regex("(?<![0-9])([257])[ ._]([01])(?![0-9])(?!\\s?(?:GB|MB|GiB|MiB))", RegexOption.IGNORE_CASE).find(t.replace("DDP", "DDP "))?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }
            val source = when {
                remux -> "REMUX"
                bluray -> "BluRay"
                has(t, "${B}(web-?dl|webdl)$E") -> "WEB-DL"
                has(t, "${B}(web-?rip|webrip)$E") -> "WEBRip"
                has(t, "${B}web$E") -> "WEB"
                has(t, "${B}hdtv$E") -> "HDTV"
                has(t, "${B}(cam|camrip|hdcam)$E") -> "CAM"
                has(t, "${B}(telesync|hdts)$E") -> "TS"
                else -> null
            }
            val service = when {
                has(t, "${B}(nf|netflix)$E") -> "Netflix"
                has(t, "${B}(amzn|amazon)$E") -> "Prime Video"
                has(t, "${B}(dsnp|disney\\+?)$E") -> "Disney+"
                has(t, "${B}(atvp|aptv)$E") -> "Apple TV+"
                has(t, "${B}hmax$E") -> "Max"
                has(t, "${B}hulu$E") -> "Hulu"
                has(t, "${B}(pcok|peacock)$E") -> "Peacock"
                has(t, "${B}(pmtp|paramount\\+?)$E") -> "Paramount+"
                has(t, "${B}(jiocinema|jiohotstar|hotstar)$E") -> "JioHotstar"
                else -> null
            }
            val size = Regex("(\\d+(?:[.,]\\d+)?)\\s?(GB|MB|GiB|MiB)", RegexOption.IGNORE_CASE).find(t)
                ?.let { "${it.groupValues[1].replace(',', '.')} ${it.groupValues[2].uppercase().replace("I", "")}" }
            val tag = Regex("\\[(RD|TB|AD|PM|DL|ED|OC|PKP)\\s*([+⚡]?)", RegexOption.IGNORE_CASE).find(name.orEmpty())
            val debrid = tag?.groupValues?.get(1)?.uppercase()
                ?: Regex("${B}(RD|TB|AD|PM)$E\\s*(instant|cached|\\+|⚡)", RegexOption.IGNORE_CASE).find(name.orEmpty())?.groupValues?.get(1)?.uppercase()
            val cached = debrid != null && (tag?.groupValues?.get(2)?.isNotEmpty() == true || has(name.orEmpty(), "(⚡|instant|cached)"))
            return StreamInfo(
                resolution, dv, p7, p5,
                hdr = when { hdr10plus -> "HDR10+"; hlg -> "HLG"; hdr10 -> "HDR10"; else -> null },
                codec, audio, channels, source, service, size, debrid, cached,
            )
        }

        fun debridName(tag: String?) = when (tag) {
            "RD" -> "Real-Debrid"; "TB" -> "TorBox"; "AD" -> "AllDebrid"; "PM" -> "Premiumize"; "DL" -> "Debrid-Link"
            "ED" -> "EasyDebrid"; "OC" -> "Offcloud"; "PKP" -> "PikPak"; else -> tag
        }
    }
}
