package com.cinemora.app.core.data.sources

import com.cinemora.app.core.player.Playable
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/** A problem with one of the user's own sources, worded for the user (never containing addresses or keys). */
open class SourceException(message: String) : IOException(message)

typealias JellyfinException = SourceException

/** How a node is drawn in the browser. */
enum class NodeStyle { Row, Poster, Episode, File }

/** A library, folder, show, film, episode or file in one of the user's sources. */
data class SourceNode(
    val id: String,
    val name: String,
    val folder: Boolean,
    val style: NodeStyle,
    /** Source-specific kind, e.g. "Series", "show", "dir". */
    val kind: String? = null,
    val poster: String? = null,
    /** Second line, e.g. "2019", "1.4 GB" or a library type. */
    val detail: String? = null,
    /** "S1 E4" for episodes. */
    val label: String? = null,
    val overview: String? = null,
    /** The show an episode belongs to, for the player title. */
    val group: String? = null,
)

/**
 * One of the user's own media sources (a server or network folder), browsable as a tree.
 * Sign-in differs per source and lives on the implementation.
 */
interface BrowsableSource {
    /** Stable id, used in routes and playback keys: "jellyfin", "emby", "plex", "webdav", "smb". */
    val id: String
    val title: String
    /** Who/where the user is signed in, or null when not connected. */
    val status: StateFlow<String?>
    suspend fun root(): List<SourceNode>
    suspend fun children(node: SourceNode): List<SourceNode>
    /** Something to play for a non-folder node. */
    suspend fun playable(node: SourceNode): Playable
    /** Request headers (session tokens, logins) for addresses on this source; empty for anything else. */
    fun headersFor(url: String): Map<String, String>
    fun signOut()
}

/**
 * Sources whose folders can be checked for videos before the user opens them (WebDAV: debrid clouds hold
 * audiobooks and ebooks next to films). False only when a folder surely has no video; errors count as "keep".
 */
interface FolderProbe {
    suspend fun hasVideos(folder: SourceNode): Boolean
}

/** Playback events a source can pass back to its server, so its own "continue watching" stays right. */
interface PlaybackReporter {
    /** Whether [key] (a [Playable.key]) belongs to this source. */
    fun owns(key: String): Boolean
    suspend fun report(key: String, event: PlaybackEvent, positionMs: Long, durationMs: Long)
    /** Where the server says the user stopped (watched on another device), if it keeps that. */
    suspend fun resumePoint(key: String): ServerResume? = null
}

/** Sources that can hold several folders (WebDAV, SMB): labels in order, and removing one. */
interface MultiLocation {
    val locations: StateFlow<List<String>>
    fun removeLocation(index: Int)
}

enum class PlaybackEvent { Start, Progress, Pause, Stop }

/** Sources whose servers mark where an episode's intro is (Jellyfin media segments, Emby chapters, Plex markers). */
interface IntroProvider {
    fun ownsIntro(key: String): Boolean
    /** Intro start and end in milliseconds, or null when the server has none. */
    suspend fun intro(key: String): LongRange?
}

/** Every source, for the player (headers, progress) and the image loader (headers). */
class SourceRegistry(val sources: List<BrowsableSource>) {
    fun byId(id: String) = sources.firstOrNull { it.id == id }
    fun headersFor(url: String): Map<String, String> {
        for (s in sources) s.headersFor(url).takeIf { it.isNotEmpty() }?.let { return it }
        return emptyMap()
    }
    /** The server's resume point for [key]; null for anything not from a server, or when it can't be reached. */
    suspend fun resumePoint(key: String): ServerResume? = reporter(key)?.let { r -> runCatching { r.resumePoint(key) }.getOrNull() }
    fun reporter(key: String): PlaybackReporter? = sources.filterIsInstance<PlaybackReporter>().firstOrNull { it.owns(key) }
    suspend fun intro(key: String): LongRange? = sources.filterIsInstance<IntroProvider>().firstOrNull { it.ownsIntro(key) }?.let { runCatching { it.intro(key) }.getOrNull() }
    /** Intro, recap and credits, chapters and timeline pictures for a video from the user's own server. */
    suspend fun markers(key: String): PlaybackMarkers =
        sources.filterIsInstance<MarkerProvider>().firstOrNull { it.ownsMarkers(key) }?.let { runCatching { it.markers(key) }.getOrNull() } ?: PlaybackMarkers()
}

/** "1.4 GB", "820 MB". */
fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "${bytes / (1L shl 20)} MB"
    bytes > 0 -> "${bytes / 1024} KB"
    else -> ""
}

private val VIDEO_EXT = Regex("\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv|mpg|mpeg|flv|3gp)$", RegexOption.IGNORE_CASE)
fun isVideoFile(name: String) = VIDEO_EXT.containsMatchIn(name)
