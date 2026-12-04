package com.cinemora.app.core.data.debrid

import kotlinx.coroutines.flow.StateFlow

/** A debrid account that can turn a torrent (by info hash) into a direct, streamable link. */
interface DebridService {
    val id: String
    val name: String
    val account: StateFlow<DebridAccount>
    val isConnected: Boolean get() = account.value is DebridAccount.Connected

    suspend fun resolveTorrent(
        infoHash: String,
        fileIdx: Int?,
        filename: String?,
        episode: Pair<Int, Int>?,
        onProgress: (ResolveProgress) -> Unit,
    ): String

    /** Which of these hashes are already cached, or null when the service can't say (Real-Debrid). */
    suspend fun cachedHashes(hashes: List<String>): Set<String>? = null
}

data class DebridFile(val id: Int, val path: String, val bytes: Long)

object DebridFiles {
    private val VIDEO = Regex("\\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|wmv|mpg|mpeg)$", RegexOption.IGNORE_CASE)
    fun isVideo(path: String) = VIDEO.containsMatchIn(path)

    /**
     * Picks the file to stream: exact filename, then the add-on's 0-based file index (mapped to the service's
     * file id by [idForIndex]), then an SxxEyy / 1x05 match, then the largest video.
     */
    fun pick(files: List<DebridFile>, fileIdx: Int?, filename: String?, episode: Pair<Int, Int>?, idForIndex: (Int) -> Int): DebridFile? {
        val videos = files.filter { isVideo(it.path) }.ifEmpty { files }
        if (filename != null) videos.firstOrNull { it.path.substringAfterLast('/').equals(filename, ignoreCase = true) }?.let { return it }
        if (fileIdx != null) files.firstOrNull { it.id == idForIndex(fileIdx) }?.takeIf { isVideo(it.path) }?.let { return it }
        if (episode != null) {
            val (s, e) = episode
            val re = Regex("(?i)(s0*${s}[ ._-]*e0*${e}(?!\\d))|(\\b0*${s}x0*${e}(?!\\d))")
            videos.filter { re.containsMatchIn(it.path) }.maxByOrNull { it.bytes }?.let { return it }
        }
        return videos.maxByOrNull { it.bytes }
    }
}

/** The connected services, and which one to use when several are. */
class DebridRegistry(val services: List<DebridService>) {
    /** The preferred service if it is connected, otherwise the first connected one. */
    fun active(preferredId: String?): DebridService? =
        services.firstOrNull { it.id == preferredId && it.isConnected } ?: services.firstOrNull { it.isConnected }
    fun byId(id: String) = services.first { it.id == id }
}
