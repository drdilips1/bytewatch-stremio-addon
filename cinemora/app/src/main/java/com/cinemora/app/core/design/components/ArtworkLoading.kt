package com.cinemora.app.core.design.components

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.cinemora.app.core.model.Title
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Gentle artwork prefetch: a few covers at a time, so covers on screen are never stuck behind covers off screen.
 * Each prefetch asks for the same sized address the cards use (so the disk copy is reused), skips the memory
 * cache and decodes tiny, which keeps it cheap on battery.
 */
object ArtworkPrefetch {
    const val PARALLEL = 3
    /** Covers beyond the last visible one to fetch ahead. */
    const val AHEAD = 12

    /** The next covers after [lastVisible], in order, sized like the cards. */
    fun nextPosters(items: List<Title>, lastVisible: Int, ahead: Int = AHEAD): List<String> =
        items.drop((lastVisible + 1).coerceAtLeast(0)).take(ahead).mapNotNull { ImageUrls.sized(it.poster, ImageUrls.POSTER) }.distinct()

    suspend fun fetch(context: Context, urls: List<String>) {
        if (urls.isEmpty()) return
        val loader = SingletonImageLoader.get(context)
        val gate = Semaphore(PARALLEL)
        coroutineScope {
            urls.map { url ->
                async {
                    gate.withPermit {
                        loader.execute(
                            ImageRequest.Builder(context).data(url)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .size(64, 96)
                                .build()
                        )
                    }
                }
            }.awaitAll()
        }
    }
}

/**
 * When Cinemeta's image server has no cover for a title, another source can supply one (TMDB, with the user's key).
 * Set by the app; null means no fallback.
 */
object ArtworkFallback {
    @Volatile var resolver: (suspend (imdbId: String, kind: String) -> String?)? = null
    private val metahub = Regex("""https://images\.metahub\.space/(poster|background)/\w+/(tt\d+)/img""")

    /** (imdbId, "poster"/"background") for Cinemeta artwork addresses. */
    fun parse(url: String?): Pair<String, String>? = url?.let { metahub.matchEntire(it) }?.let { it.groupValues[2] to it.groupValues[1] }

    suspend fun alternative(url: String?): String? {
        val (id, kind) = parse(url) ?: return null
        return runCatching { resolver?.invoke(id, kind) }.getOrNull()
    }

    /** Wait before retry [attempt] (0-based): 1.5 s, 3 s, 6 s, 12 s, then every 15 s while the cover is on screen. */
    fun backoffMs(attempt: Int): Long = (1500L shl attempt.coerceAtMost(4)).coerceAtMost(15_000L)
}
