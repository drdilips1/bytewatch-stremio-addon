package com.cinemora.app.core.cast

import android.net.Uri

/**
 * Which videos can go to a Chromecast. The Chromecast fetches the video itself, from the address alone: it can't
 * send the extra headers or logins some streams need, and it can't reach files on this phone or a network share.
 */
object CastRules {
    sealed interface Verdict {
        data object Yes : Verdict
        data class No(val reason: String) : Verdict
    }

    fun check(uri: String, headers: Map<String, String>, origin: String): Verdict {
        val scheme = runCatching { Uri.parse(uri).scheme?.lowercase() }.getOrNull()
        return when {
            scheme == "content" || scheme == "file" -> Verdict.No("Files on this phone can't be cast")
            scheme == "smb" || origin == "Network folder" -> Verdict.No("Network-folder videos can't be cast")
            scheme != "http" && scheme != "https" -> Verdict.No("This video can't be cast")
            headers.isNotEmpty() -> Verdict.No("This stream needs a login the Chromecast can't send")
            else -> Verdict.Yes
        }
    }

    /** The content type the Chromecast is told, from the file name; most debrid links are MP4 or MKV. */
    fun mimeType(uri: String): String {
        val path = runCatching { Uri.parse(uri).path }.getOrNull().orEmpty().lowercase()
        return when {
            path.endsWith(".m3u8") -> "application/x-mpegURL"
            path.endsWith(".mpd") -> "application/dash+xml"
            path.endsWith(".mkv") -> "video/x-matroska"
            path.endsWith(".webm") -> "video/webm"
            else -> "video/mp4"
        }
    }
}
