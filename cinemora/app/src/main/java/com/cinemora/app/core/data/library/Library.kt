package com.cinemora.app.core.data.library

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import com.cinemora.app.core.model.Title
import com.cinemora.app.core.model.TitleType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "library")
data class LibraryEntry(
    @PrimaryKey val id: String,
    val type: String,
    val name: String,
    val poster: String?,
    val background: String?,
    val year: String?,
    val rating: Double?,
    val watchlist: Boolean,
    val favourite: Boolean,
    val updatedAt: Long,
) {
    fun toTitle() = Title(id, TitleType.from(type), name, poster, background, null, year, rating)
}

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library WHERE watchlist = 1 ORDER BY updatedAt DESC")
    fun watchlist(): Flow<List<LibraryEntry>>

    @Query("SELECT * FROM library WHERE favourite = 1 ORDER BY updatedAt DESC")
    fun favourites(): Flow<List<LibraryEntry>>

    @Query("SELECT * FROM library WHERE id = :id")
    fun observe(id: String): Flow<LibraryEntry?>

    @Query("SELECT * FROM library WHERE id = :id")
    suspend fun get(id: String): LibraryEntry?

    @Upsert
    suspend fun upsert(entry: LibraryEntry)

    @Query("DELETE FROM library WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM library")
    suspend fun clear()
}

@Database(entities = [LibraryEntry::class], version = 1, exportSchema = false)
abstract class CinemoraDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, CinemoraDatabase::class.java, "cinemora.db").build()
    }
}

/** Watchlist and favourites, stored only on this device. */
class LibraryRepository(private val dao: LibraryDao) {
    val watchlist: Flow<List<Title>> = dao.watchlist().map { list -> list.map { it.toTitle() } }
    val favourites: Flow<List<Title>> = dao.favourites().map { list -> list.map { it.toTitle() } }
    fun state(id: String): Flow<LibraryEntry?> = dao.observe(id)

    suspend fun toggleWatchlist(title: Title) = update(title) { it.copy(watchlist = !it.watchlist) }
    suspend fun toggleFavourite(title: Title) = update(title) { it.copy(favourite = !it.favourite) }
    suspend fun clear() = dao.clear()

    private suspend fun update(title: Title, change: (LibraryEntry) -> LibraryEntry) {
        val current = dao.get(title.id) ?: LibraryEntry(
            title.id, title.type.key, title.name, title.poster, title.background, title.year, title.rating,
            watchlist = false, favourite = false, updatedAt = 0,
        )
        val next = change(current).copy(updatedAt = System.currentTimeMillis())
        if (!next.watchlist && !next.favourite) dao.delete(title.id) else dao.upsert(next)
    }
}
