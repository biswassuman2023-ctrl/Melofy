package com.opentune.app.data.library

import android.content.Context
import androidx.room.Room
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.db.OpenTuneMigrations
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.repository.LibraryStore
import com.opentune.app.data.repository.RoomFavouritesRepository
import com.opentune.app.data.repository.RoomPlayHistoryRepository
import com.opentune.app.data.repository.RoomUserPlaylistRepository
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.sync.SyncTriggers
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertTrue

/** The real library repositories on a database of their own, with a clock the test moves. */
class LibraryTestDatabase(context: Context, file: String? = null) {
    var now = 1_000L
    val clock = object : Clock() {
        override fun instant(): Instant = Instant.ofEpochMilli(now)
        override fun withZone(zone: java.time.ZoneId) = this
        override fun getZone() = ZoneOffset.UTC
    }

    val database: OpenTuneDatabase = if (file == null) {
        Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).addCallback(SyncTriggers).build()
    } else {
        Room.databaseBuilder(context, OpenTuneDatabase::class.java, file).addMigrations(*OpenTuneMigrations.ALL).addCallback(SyncTriggers).build()
    }
    val store = LibraryStore(database, clock)
    val favourites = RoomFavouritesRepository(store)
    val history = RoomPlayHistoryRepository(store)
    val playlists = RoomUserPlaylistRepository(store)

    /** A song Melofy knows, found at the provider "test". */
    suspend fun song(id: String, title: String = "Song $id", artist: String? = "Artist"): SongDetails {
        database.songIdentityDao().insert(SongIdentityEntity(id, "test", "ref-$id"))
        return details(id, title, artist)
    }

    fun count(table: String): Int = database.openHelper.writableDatabase.query("SELECT COUNT(*) FROM $table").use {
        it.moveToFirst()
        it.getInt(0)
    }

    companion object {
        fun details(id: String, title: String = "Song $id", artist: String? = "Artist") =
            SongDetails(SongId(id), title, artist, duration = 4.minutes)
    }
}

fun <T> AppResult<T>.ok(): T {
    assertTrue("failed: $this", this is AppResult.Success)
    return (this as AppResult.Success).value
}
