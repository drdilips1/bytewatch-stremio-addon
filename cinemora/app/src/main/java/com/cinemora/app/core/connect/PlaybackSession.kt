package com.cinemora.app.core.connect

import org.json.JSONObject

/**
 * Cinemora Connect groundwork: one description of "what is playing", the same on every device.
 *
 * It names the content (an IMDb id with season and episode, or a server item) and where it is, never how to fetch it:
 * there is deliberately no URL, header or login field, so a session can't carry a debrid link or a token to another
 * device. A receiving device finds its own stream from [contentId] with its own logins (see [Resolve]).
 *
 * Nothing sends sessions between devices yet; that is Phase 18 (handoff) and Phase 19 (sync).
 */
data class PlaybackSession(
    val sessionId: String,
    /** "tt0133093", "tt0944947:1:2", "jellyfin:abc123", "smb:host/share/path"… (the player's key). */
    val contentId: String,
    /** Where the stream came from: an add-on or service name ("Torrentio", "Jellyfin", "Local file"). */
    val source: String,
    val title: String,
    val positionMs: Long,
    val durationMs: Long = 0,
    val playing: Boolean = false,
    val speed: Float = 1f,
    /** Language codes, not track indexes: track order differs between two copies of the same film. */
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val subtitlesOn: Boolean = false,
    val deviceId: String,
    val deviceName: String,
    /** Wall-clock time of this report, from the reporting device. */
    val updatedAt: Long,
) {
    val kind: ContentKind get() = ContentKind.of(contentId)
    val season: Int? get() = if (kind == ContentKind.Episode) contentId.split(':')[1].toIntOrNull() else null
    val episode: Int? get() = if (kind == ContentKind.Episode) contentId.split(':')[2].toIntOrNull() else null
    val imdbId: String? get() = contentId.takeIf { it.startsWith("tt") }?.substringBefore(':')

    /** How another device would play this: find its own stream, open the same server item, or not at all. */
    val resolve: Resolve get() = when {
        imdbId != null -> Resolve.FindStream
        contentId.startsWith("jellyfin:") || contentId.startsWith("emby:") || contentId.startsWith("plex:") -> Resolve.SameServer
        else -> Resolve.ThisDeviceOnly
    }

    fun encode(): String = JSONObject().apply {
        put("v", 1); put("session", sessionId); put("content", contentId); put("source", source); put("title", title)
        put("pos", positionMs); put("dur", durationMs); put("playing", playing); put("speed", speed.toDouble())
        audioLanguage?.let { put("audio", it) }; subtitleLanguage?.let { put("sub", it) }; put("subOn", subtitlesOn)
        put("device", deviceId); put("deviceName", deviceName); put("at", updatedAt)
    }.toString()

    companion object {
        /** Reads a session; null for anything malformed or missing a required field. Unknown fields are ignored. */
        fun decode(text: String): PlaybackSession? = runCatching {
            val o = JSONObject(text)
            PlaybackSession(
                sessionId = o.getString("session"), contentId = o.getString("content"), source = o.optString("source"),
                title = o.optString("title"), positionMs = o.getLong("pos").coerceAtLeast(0), durationMs = o.optLong("dur"),
                playing = o.optBoolean("playing"), speed = o.optDouble("speed", 1.0).toFloat().coerceIn(0.25f, 4f),
                audioLanguage = o.optString("audio").ifEmpty { null }, subtitleLanguage = o.optString("sub").ifEmpty { null },
                subtitlesOn = o.optBoolean("subOn"), deviceId = o.getString("device"), deviceName = o.optString("deviceName"),
                updatedAt = o.getLong("at"),
            )
        }.getOrNull()
    }
}

enum class ContentKind {
    Movie, Episode, ServerItem, File;

    companion object {
        fun of(id: String): ContentKind = when {
            id.startsWith("tt") && id.count { it == ':' } == 2 -> Episode
            id.startsWith("tt") -> Movie
            id.startsWith("jellyfin:") || id.startsWith("emby:") || id.startsWith("plex:") -> ServerItem
            else -> File
        }
    }
}

enum class Resolve {
    /** The receiver searches its own add-ons and debrid accounts for the same IMDb id. */
    FindStream,
    /** The receiver opens the same item on the same Jellyfin, Emby or Plex server with its own login. */
    SameServer,
    /** A phone file, an SMB/WebDAV path or a pasted link: it stays on the device that has it. */
    ThisDeviceOnly,
}

/**
 * Who may change a session. The device playing it owns it; another device's report only wins after an explicit
 * handoff (a new owner) or once the owner has gone quiet, so two devices never keep overwriting each other.
 */
object SessionRules {
    /** An owner that hasn't reported for this long is treated as gone. */
    const val OWNER_TIMEOUT_MS = 2 * 60_000L

    /** Whether [incoming] should replace [current]. [handoff] is true when the user moved playback on purpose. */
    fun accept(current: PlaybackSession?, incoming: PlaybackSession, now: Long, handoff: Boolean = false): Boolean {
        if (current == null || current.contentId != incoming.contentId) return true
        if (handoff) return true
        if (incoming.deviceId == current.deviceId) return incoming.updatedAt >= current.updatedAt
        val ownerQuiet = now - current.updatedAt > OWNER_TIMEOUT_MS
        return ownerQuiet && incoming.updatedAt > current.updatedAt
    }
}
