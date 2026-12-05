package com.cinemora.app.core.data.addons

/** What a badge describes; the UI picks a colour per kind. */
enum class BadgeKind { Resolution, Hdr, DolbyVision, Codec, Audio, Source, Service, Size, SizeLarge, Cached, Warning, Info, Language }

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
    /** Audio languages named in the stream's title (ISO 639-1), e.g. "en", "hi". */
    val languages: Set<String> = emptySet(),
    /** "Multi" / "Dual audio" releases carry more than one audio language. */
    val multiAudio: Boolean = false,
) {
    /**
     * How well this stream matches the language preference (lower is better). Untagged releases are
     * assumed English, as most are. A stream with several preferred languages ranks slightly higher.
     */
    fun languageRank(preferred: List<String>): Double {
        if (preferred.isEmpty()) return 0.0
        val langs = languages.ifEmpty { if (multiAudio) emptySet() else setOf("en") }
        if (langs.isEmpty()) return 0.4 // multi-audio, languages unnamed: probably includes English
        val hits = preferred.indices.filter { preferred[it] in langs }
        if (hits.isEmpty()) return preferred.size.toDouble()
        return hits.first() - 0.1 * (hits.size - 1)
    }

    /** Size in gigabytes, from "7.9 GB" / "830 MB". */
    val sizeGb: Double? get() = Regex("([\\d.]+)\\s?(GB|MB)").find(size.orEmpty())?.let { m ->
        m.groupValues[1].toDoubleOrNull()?.let { if (m.groupValues[2] == "MB") it / 1024 else it }
    }

    /** Real-Debrid refuses WEB releases. */
    val blockedOnRealDebrid: Boolean get() = debrid == "RD" && (source == "WEB-DL" || source == "WEBRip" || source == "WEB")

    fun badges(deviceSupportsDolbyVision: Boolean): List<Badge> = buildList {
        service?.let { add(Badge(it, BadgeKind.Service)) }
        resolution?.let { add(Badge(if (it == "2160p") "4K" else it, BadgeKind.Resolution)) }
        // Size near the front: files over 10 GB are shown quieter (one-tap Play skips them).
        this@StreamInfo.size?.let { add(Badge(it, if ((sizeGb ?: 0.0) > 10.0) BadgeKind.SizeLarge else BadgeKind.Size)) }
        source?.let { add(Badge(it, BadgeKind.Source)) }
        if (dolbyVision) add(Badge(if (dvProfile7) "DV P7" else "Dolby Vision", BadgeKind.DolbyVision))
        hdr?.let { add(Badge(it, BadgeKind.Hdr)) }
        codec?.let { add(Badge(it, BadgeKind.Codec)) }
        audio.forEach { add(Badge(it, BadgeKind.Audio)) }
        channels?.let { add(Badge(it, BadgeKind.Audio)) }
        languageLabel()?.let { add(Badge(it, BadgeKind.Language)) }
        when {
            dvProfile7 -> add(Badge("Plays as HDR10", BadgeKind.Info))
            dvOnly && !deviceSupportsDolbyVision -> add(Badge("DV only · colours may be off", BadgeKind.Warning))
        }
        if (source == "CAM" || source == "TS") add(Badge("Low quality", BadgeKind.Warning))
        if (blockedOnRealDebrid) add(Badge("Blocked on Real-Debrid", BadgeKind.Warning))
    }

    /** "Hindi", "Eng + Hin", "Multi"; nothing for plain English releases. */
    fun languageLabel(): String? {
        val named = languages.toList().sortedBy { LANGUAGE_ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } }
        return when {
            named.isEmpty() -> if (multiAudio) "Multi audio" else null
            named == listOf("en") -> if (multiAudio) "Multi audio" else null
            named.size == 1 -> LANGUAGE_NAMES[named[0]] ?: named[0].uppercase()
            named.size <= 3 -> named.joinToString(" + ") { (LANGUAGE_NAMES[it] ?: it).take(3) }
            else -> "Multi audio"
        }
    }

    companion object {
        val LANGUAGE_NAMES = linkedMapOf(
            "en" to "English", "hi" to "Hindi", "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam", "kn" to "Kannada",
            "bn" to "Bengali", "mr" to "Marathi", "pa" to "Punjabi", "es" to "Spanish", "fr" to "French", "de" to "German",
            "it" to "Italian", "pt" to "Portuguese", "ru" to "Russian", "ja" to "Japanese", "ko" to "Korean", "zh" to "Chinese",
            "ar" to "Arabic", "tr" to "Turkish",
        )
        private val LANGUAGE_ORDER = LANGUAGE_NAMES.keys.toList()
        private val LANGUAGE_TOKENS = listOf(
            "en" to "english|eng|🇬🇧|🇺🇸", "hi" to "hindi|hin|🇮🇳", "ta" to "tamil|tam", "te" to "telugu|tel", "ml" to "malayalam",
            "kn" to "kannada|kan", "bn" to "bengali|bangla", "mr" to "marathi", "pa" to "punjabi",
            "es" to "spanish|spa|español|espanol|latino|castellano|🇪🇸|🇲🇽", "fr" to "french|fre|fra|truefrench|vff|vfi|🇫🇷",
            "de" to "german|ger|deu|🇩🇪", "it" to "italian|ita|🇮🇹", "pt" to "portuguese|por|dublado|🇧🇷|🇵🇹",
            "ru" to "russian|rus|🇷🇺", "ja" to "japanese|jpn|🇯🇵", "ko" to "korean|kor|🇰🇷", "zh" to "chinese|chi|mandarin|cantonese|🇨🇳|🇭🇰",
            "ar" to "arabic|ara", "tr" to "turkish|tur",
        )

        fun detectLanguages(t: String): Set<String> = LANGUAGE_TOKENS.filter { (_, re) ->
            // Flags are emoji, not words, so they need no boundaries.
            val (flags, words) = re.split('|').partition { w -> w.any { it.code > 0x2000 } }
            (words.isNotEmpty() && has(t, "${B}(${words.joinToString("|")})$E")) || flags.any { it in t }
        }.mapTo(LinkedHashSet()) { it.first }

        private fun has(text: String, re: String) = Regex(re, RegexOption.IGNORE_CASE).containsMatchIn(text)
        private const val B = "(?<![a-z0-9])" // word boundary that also treats . _ - as separators
        private const val E = "(?![a-z0-9])"

        /** "7.9 GB" / "830 MB" from bytes. */
        fun formatSize(bytes: Long): String {
            val gb = bytes / 1_073_741_824.0
            return if (gb >= 1) "%.1f GB".format(java.util.Locale.US, gb) else "%.0f MB".format(java.util.Locale.US, bytes / 1_048_576.0)
        }

        fun parse(name: String?, description: String?, filename: String? = null, addonName: String? = null, videoSize: Long? = null): StreamInfo {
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
            val size = videoSize?.let(::formatSize) ?: Regex("(\\d+(?:[.,]\\d+)?)\\s?(GB|MB|GiB|MiB)", RegexOption.IGNORE_CASE).find(t)
                ?.let { "${it.groupValues[1].replace(',', '.')} ${it.groupValues[2].uppercase().replace("I", "")}" }
            val tag = Regex("\\[(RD|TB|AD|PM|DL|ED|OC|PKP)\\s*([+⚡]?)", RegexOption.IGNORE_CASE).find(name.orEmpty())
            val debrid = tag?.groupValues?.get(1)?.uppercase()
                ?: Regex("${B}(RD|TB|AD|PM)$E\\s*(instant|cached|\\+|⚡)", RegexOption.IGNORE_CASE).find(name.orEmpty())?.groupValues?.get(1)?.uppercase()
                // Add-ons run by a service (TorBox's own) name it instead of tagging.
                ?: when {
                    has("${name.orEmpty()} ${addonName.orEmpty()}", "torbox") -> "TB"
                    has("${name.orEmpty()} ${addonName.orEmpty()}", "real[ ._-]?debrid") -> "RD"
                    else -> null
                }
            val cached = debrid != null && (tag?.groupValues?.get(2)?.isNotEmpty() == true || has(name.orEmpty(), "(⚡|instant|cached)"))
            return StreamInfo(
                resolution, dv, p7, p5,
                hdr = when { hdr10plus -> "HDR10+"; hlg -> "HLG"; hdr10 -> "HDR10"; else -> null },
                codec, audio, channels, source, service, size, debrid, cached,
                languages = detectLanguages(t),
                multiAudio = has(t, "${B}(multi|dual[ ._-]?audio|multi[ ._-]?audio)$E"),
            )
        }

        fun debridName(tag: String?) = when (tag) {
            "RD" -> "Real-Debrid"; "TB" -> "TorBox"; "AD" -> "AllDebrid"; "PM" -> "Premiumize"; "DL" -> "Debrid-Link"
            "ED" -> "EasyDebrid"; "OC" -> "Offcloud"; "PKP" -> "PikPak"; else -> tag
        }
    }
}
