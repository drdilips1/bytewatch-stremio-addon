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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.cinemora.app.core.data.addons.AddonDao
import com.cinemora.app.core.data.addons.AddonEntry
import com.cinemora.app.core.data.playback.PlaybackDao
import com.cinemora.app.core.data.playback.PlaybackEntry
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

    @Query("SELECT * FROM library")
    suspend fun all(): List<LibraryEntry>
}

@Database(entities = [LibraryEntry::class, PlaybackEntry::class, AddonEntry::class], version = 3, exportSchema = false)
abstract class CinemoraDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    abstract fun playback(): PlaybackDao
    abstract fun addons(): AddonDao

    companion object {
        private val ADD_PLAYBACK = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `playback` (`key` TEXT NOT NULL, `uri` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                        "`origin` TEXT NOT NULL, `positionMs` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, " +
                        "`finished` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))"
                )
            }
        }

        private val ADD_ADDONS = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `addons` (`manifestUrl` TEXT NOT NULL, `manifestJson` TEXT NOT NULL, " +
                        "`position` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `installedAt` INTEGER NOT NULL, PRIMARY KEY(`manifestUrl`))"
                )
            }
        }

        fun create(context: Context) = Room.databaseBuilder(context, CinemoraDatabase::class.java, "cinemora.db")
            .addMigrations(ADD_PLAYBACK, ADD_ADDONS)
            .build()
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
    suspend fun all(): List<LibraryEntry> = dao.all()

    /** Adds to the watchlist (never removes); returns false if it was already there. */
    suspend fun addToWatchlist(title: Title): Boolean {
        if (dao.get(title.id)?.watchlist == true) return false
        update(title) { it.copy(watchlist = true) }
        return true
    }

    /** Restores an entry from a backup, keeping whichever copy changed last. */
    suspend fun import(entry: LibraryEntry) {
        val old = dao.get(entry.id)
        if (old == null || old.updatedAt < entry.updatedAt) dao.upsert(entry)
    }

    private suspend fun update(title: Title, change: (LibraryEntry) -> LibraryEntry) {
        val current = dao.get(title.id) ?: LibraryEntry(
            title.id, title.type.key, title.name, title.poster, title.background, title.year, title.rating,
            watchlist = false, favourite = false, updatedAt = 0,
        )
        val next = change(current).copy(updatedAt = System.currentTimeMillis())
        // A title taken off both lists is kept (hidden) with its time, so Continuity sync can pass on the removal.
        dao.upsert(next)
    }
}
