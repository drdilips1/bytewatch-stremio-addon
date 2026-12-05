package com.cinemora.app.core.data.sources

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Where the user's own server says they stopped, and when (epoch ms, if the server says). */
data class ServerResume(val positionMs: Long, val playedAtMs: Long?)

object ResumeParsing {
    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.l(k: String) = (this[k] as? JsonPrimitive)?.longOrNull

    /** Jellyfin/Emby item: UserData.PlaybackPositionTicks (100 ns) and LastPlayedDate (ISO 8601). Watched items have no resume point. */
    fun jellyfin(item: JsonObject): ServerResume? {
        val ud = item["UserData"] as? JsonObject ?: return null
        if ((ud["Played"] as? JsonPrimitive)?.booleanOrNull == true && (ud.l("PlaybackPositionTicks") ?: 0) == 0L) return null
        val pos = (ud.l("PlaybackPositionTicks") ?: return null) / 10_000
        if (pos <= 0) return null
        val at = ud.s("LastPlayedDate")?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
        return ServerResume(pos, at)
    }

    /** Plex metadata: viewOffset (ms) and lastViewedAt (epoch seconds). */
    fun plex(meta: JsonObject): ServerResume? {
        val pos = meta.l("viewOffset")?.takeIf { it > 0 } ?: return null
        return ServerResume(pos, meta.l("lastViewedAt")?.times(1000))
    }
}

/** Which position playback starts from, and where it came from (for the opening note). */
object ResumeChoice {
    data class Start(val positionMs: Long, val fromServer: Boolean)

    /**
     * An exact start (a refreshed link) always wins. Otherwise the more recent of Cinemora's own saved place and the
     * server's (so a film started on the TV continues here); positions under 30 s count as "from the start".
     */
    fun pick(explicit: Long?, ownPositionMs: Long?, ownFinished: Boolean, ownUpdatedAt: Long?, server: ServerResume?): Start {
        if (explicit != null) return Start(explicit, false)
        val own = ownPositionMs?.takeIf { !ownFinished && it > 30_000 }
        val srv = server?.positionMs?.takeIf { it > 30_000 }
        return when {
            srv == null -> Start(own ?: 0L, false)
            own == null -> if (ownFinished && ownUpdatedAt != null && (server.playedAtMs ?: 0) < ownUpdatedAt) Start(0L, false) else Start(srv, true)
            server.playedAtMs != null && ownUpdatedAt != null && server.playedAtMs > ownUpdatedAt + 60_000 -> Start(srv, true)
            else -> Start(own, false)
        }
    }
}
