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

    @Query("SELECT * FROM playback ORDER BY updatedAt DESC LIMIT 50")
    fun recent(): Flow<List<PlaybackEntry>>

    @Query("SELECT * FROM playback WHERE `key` = :key")
    suspend fun get(key: String): PlaybackEntry?

    @Upsert
    suspend fun upsert(entry: PlaybackEntry)

    @Query("DELETE FROM playback WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM playback")
    suspend fun clear()
}

class PlaybackRepository(private val dao: PlaybackDao) {
    val continueWatching = dao.continueWatching()
    val recent = dao.recent()
    suspend fun get(key: String) = dao.get(key)
    suspend fun remove(key: String) = dao.delete(key)
    suspend fun clear() = dao.clear()

    /** Records progress. Only reaching (almost) the end marks an item finished: opening it never does. */
    suspend fun save(key: String, uri: String, title: String, origin: String, positionMs: Long, durationMs: Long, ended: Boolean) {
        if (durationMs <= 0 && positionMs <= 0) return
        val finished = ended || (durationMs > 0 && positionMs >= durationMs * 0.95)
        dao.upsert(PlaybackEntry(key, uri, title, origin, if (finished) 0 else positionMs, durationMs, finished, System.currentTimeMillis()))
    }
}
