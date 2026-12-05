package com.cinemora.app.core.data.playback

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One played item and where the user stopped. `key` is stable per item (a content URI or URL). */
@Entity(tableName = "playback")
data class PlaybackEntry(
    @PrimaryKey val key: String,
    val uri: String,
    val title: String,
    val origin: String,          // "Local file", "Link", later a source name
    val positionMs: Long,
    val durationMs: Long,
    val finished: Boolean,
    val updatedAt: Long,
) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    /** Streams from add-ons are keyed by IMDb id ("tt123" or "tt123:season:episode"), which gives us artwork. */
    val imdbId: String? get() = key.substringBefore(':').takeIf { IMDB.matches(it) }
    val episode: Pair<Int, Int>? get() = key.split(':').takeIf { imdbId != null && it.size == 3 }
        ?.let { p -> p[1].toIntOrNull()?.let { s -> p[2].toIntOrNull()?.let { e -> s to e } } }
    val artwork: String? get() = imdbId?.let { "https://images.metahub.space/background/medium/$it/img" }
    val poster: String? get() = imdbId?.let { "https://images.metahub.space/poster/medium/$it/img" }
    /** The show or film name, without the " · S1 E2 · Episode name" part added for episodes. */
    val displayName: String get() = title.substringBefore(" · ")
    val episodeLine: String? get() = title.substringAfter(" · ", "").ifEmpty { null }
    val remainingMs: Long get() = (durationMs - positionMs).coerceAtLeast(0)

    private companion object { val IMDB = Regex("tt\\d{5,}") }
}

@Dao
interface PlaybackDao {
    @Query("SELECT * FROM playback WHERE finished = 0 AND positionMs > 30000 ORDER BY updatedAt DESC LIMIT 20")
    fun continueWatching(): Flow<List<PlaybackEntry>>

    /** Entries marked watched by hand have no uri and can't be replayed, so they're left out. */
    @Query("SELECT * FROM playback WHERE uri != '' ORDER BY updatedAt DESC LIMIT 50")
    fun recent(): Flow<List<PlaybackEntry>>

    /** Every episode entry of one show ("tt123:1:2" keys). */
    @Query("SELECT * FROM playback WHERE `key` LIKE :prefix || ':%'")
    fun forShow(prefix: String): Flow<List<PlaybackEntry>>

    /** Episode entries of all shows, newest first, for Continue Series. */
    @Query("SELECT * FROM playback WHERE `key` LIKE 'tt%:%:%' ORDER BY updatedAt DESC LIMIT 400")
    fun episodes(): Flow<List<PlaybackEntry>>

    @Query("SELECT * FROM playback WHERE `key` = :key")
    suspend fun get(key: String): PlaybackEntry?

    @Upsert
    suspend fun upsert(entry: PlaybackEntry)

    @Query("DELETE FROM playback WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM playback")
    suspend fun clear()

    /** Entries keyed by IMDb id: the ones that mean the same thing on another device. */
    @Query("SELECT * FROM playback WHERE `key` LIKE 'tt%'")
    suspend fun portable(): List<PlaybackEntry>
}

const val WATCHED_FRACTION = 0.9

class PlaybackRepository(private val dao: PlaybackDao) {
    val continueWatching = dao.continueWatching()
    val recent = dao.recent()
    suspend fun get(key: String) = dao.get(key)
    suspend fun remove(key: String) = dao.delete(key)
    suspend fun clear() = dao.clear()
    suspend fun portable(): List<PlaybackEntry> = dao.portable()

    /** Restores an entry from a backup (without its stream address), keeping whichever copy changed last. */
    suspend fun import(entry: PlaybackEntry) {
        val old = dao.get(entry.key)
        if (old == null || old.updatedAt < entry.updatedAt) dao.upsert(entry.copy(uri = old?.uri ?: ""))
    }
    fun forShow(imdbId: String) = dao.forShow(imdbId)
    val episodes = dao.episodes()

    /** Marks an item watched (or not) by hand, keeping any real playback entry's link. */
    suspend fun setWatched(key: String, title: String, watched: Boolean) {
        val old = dao.get(key)
        if (!watched) {
            if (old == null) return
            if (old.uri.isEmpty()) dao.delete(key) else dao.upsert(old.copy(finished = false, positionMs = 0, updatedAt = System.currentTimeMillis()))
            return
        }
        dao.upsert(
            (old ?: PlaybackEntry(key, "", title, "Marked watched", 0, 0, true, 0))
                .copy(finished = true, positionMs = 0, updatedAt = System.currentTimeMillis())
        )
    }

    /** Records progress. Only reaching 90% (where credits usually start) marks an item finished: opening it never does. */
    suspend fun save(key: String, uri: String, title: String, origin: String, positionMs: Long, durationMs: Long, ended: Boolean) {
        if (durationMs <= 0 && positionMs <= 0) return
        val finished = ended || (durationMs > 0 && positionMs >= durationMs * WATCHED_FRACTION)
        dao.upsert(PlaybackEntry(key, uri, title, origin, if (finished) 0 else positionMs, durationMs, finished, System.currentTimeMillis()))
    }
}
