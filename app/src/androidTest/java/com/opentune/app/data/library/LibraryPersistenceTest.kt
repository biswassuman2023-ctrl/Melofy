package com.opentune.app.data.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.entity.PlaylistSongEntity
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.PlayHistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Favourites, playlists and the play history in a real Room database. */
@RunWith(AndroidJUnit4::class)
class LibraryPersistenceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var db = LibraryTestDatabase(context)

    @After
    fun tearDown() {
        db.database.close()
        context.deleteDatabase(FILE)
    }

    @Test
    fun aFavouriteKeepsItsDetailsRefsAndTime() = runBlocking {
        val song = db.song("a").copy(album = "Album", artworkUrl = "https://art.test/a", isrc = "USABC1234567")
        db.favourites.add(song).ok()
        db.now = 2_000
        db.favourites.add(song).ok() // already one: its time stays
        val saved = db.favourites.favourites().first().ok().single()
        assertEquals(1_000L, saved.addedAt.toEpochMilli())
        assertEquals("ref-a", saved.song.refs.single().externalId)
        assertEquals(listOf("Song a", "Album", "https://art.test/a", "USABC1234567"), saved.song.run { listOf(title, album?.title, artwork?.url, isrc) })
        assertEquals(true, db.favourites.isFavourite(SongId("a")).first())
        assertEquals(false, db.favourites.isFavourite(SongId("b")).first())
    }

    @Test
    fun theNewestFavouriteComesFirstAndUndoKeepsItsTime() = runBlocking {
        listOf("a", "b", "c").forEach {
            db.now += 1
            db.favourites.add(db.song(it)).ok()
        }
        assertEquals(listOf("c", "b", "a"), favouriteIds())
        val removed = db.favourites.remove(SongId("b")).ok()!!
        assertEquals(listOf("c", "a"), favouriteIds())
        assertNull(db.favourites.remove(SongId("b")).ok())
        db.now = 9_000
        db.favourites.restore(removed).ok()
        assertEquals(listOf("c", "b", "a"), favouriteIds())
    }

    @Test
    fun aSongMelofyDoesNotKnowIsNotSaved() = runBlocking {
        val stranger = LibraryTestDatabase.details("x")
        assertEquals(AppResult.Failure(AppError.NotFound), db.favourites.add(stranger))
        assertEquals(AppResult.Failure(AppError.NotFound), db.history.record(stranger))
        assertEquals(0, db.count("song"))
    }

    @Test
    fun aFailedChangeLeavesNothingBehind() = runBlocking {
        // The playlist row goes in first, then the unknown song fails: both must go.
        assertEquals(AppResult.Failure(AppError.NotFound), db.playlists.create("Late", LibraryTestDatabase.details("x")))
        assertEquals(0, db.count("playlist"))
        val result = db.store.change {
            db.store.saveSong(db.song("a"))
            throw IllegalStateException("stop")
        }
        assertEquals(AppResult.Failure(AppError.Unexpected("stop")), result)
        assertEquals(0, db.count("song"))
    }

    @Test
    fun newDetailsNeverReplaceAKnownValueWithAnEmptyOne() = runBlocking {
        val song = db.song("a").copy(album = "Album", artworkUrl = "https://art.test/a")
        db.favourites.add(song).ok()
        db.history.record(song.copy(title = "Song a (new)", artist = " ", album = null, artworkUrl = "", duration = null)).ok()
        val saved = db.favourites.favourites().first().ok().single().song
        assertEquals("Song a (new)", saved.title)
        assertEquals("Artist", saved.artists.single().name)
        assertEquals("Album", saved.album?.title)
        assertEquals("https://art.test/a", saved.artwork?.url)
        assertEquals(240_000L, saved.duration?.inWholeMilliseconds)
    }

    @Test
    fun aSongGoesOnlyWhenNothingUsesItAndItsIdentityNever() = runBlocking {
        val song = db.song("a")
        val playlist = db.playlists.create("Late", song).ok()
        db.favourites.add(song).ok()
        db.history.record(song).ok()
        db.favourites.remove(song.id).ok()
        assertEquals(1, db.count("song"))
        db.history.clear().ok()
        assertEquals(1, db.count("song"))
        db.playlists.delete(playlist).ok()
        assertEquals(0, db.count("song"))
        assertEquals(0, db.count("playlist_song"))
        assertEquals(1, db.count("song_identity"))
    }

    @Test
    fun aPlaylistHoldsASongOnceInTheUsersOrder() = runBlocking {
        val id = playlistOf("a", "b", "c", "d")
        assertEquals(false, db.playlists.add(id, db.song("b")).ok())
        assertEquals("abcd", order(id))
        db.playlists.move(id, SongId("d"), null).ok()
        assertEquals("dabc", order(id))
        db.playlists.move(id, SongId("d"), SongId("b")).ok()
        assertEquals("abdc", order(id))
        db.playlists.move(id, SongId("a"), SongId("c")).ok()
        assertEquals("bdca", order(id))
        db.playlists.move(id, SongId("b"), null).ok()
        assertEquals("bdca", order(id))
        assertEquals(AppResult.Failure(AppError.NotFound), db.playlists.move(id, SongId("b"), SongId("b")))
        assertEquals(AppResult.Failure(AppError.NotFound), db.playlists.move(id, SongId("x"), null))
        assertEquals("bdca", order(id))
        assertEquals((0..3).toList(), positions(id))
    }

    @Test
    fun aRemovedPlaylistSongComesBackToItsPlace() = runBlocking {
        val id = playlistOf("a", "b", "c")
        val removed = db.playlists.remove(id, SongId("b")).ok()!!
        assertEquals("ac", order(id))
        assertEquals(listOf(0, 1), positions(id))
        db.playlists.restore(removed).ok()
        assertEquals("abc", order(id))
        db.playlists.restore(removed).ok() // twice changes nothing
        assertEquals("abc", order(id))
        // The list became shorter meanwhile: as near to its place as it can be.
        val last = db.playlists.remove(id, SongId("c")).ok()!!
        db.playlists.remove(id, SongId("b")).ok()
        db.playlists.restore(last).ok()
        assertEquals("ac", order(id))
        // Or the playlist is gone.
        db.playlists.delete(id).ok()
        assertEquals(AppResult.Failure(AppError.NotFound), db.playlists.restore(last))
    }

    @Test
    fun playlistsAreNamedCountedAndOrderedByTheirLastChange() = runBlocking {
        val first = playlistOf("a", "b", "c", "d", "e", "f")
        db.now += 1
        val second = db.playlists.create("  Same  ").ok()
        db.now += 1
        db.playlists.create("Same").ok()
        assertEquals(listOf("Same", "Same", "Late"), playlistNames())
        db.now += 1
        db.playlists.rename(first, " Later ").ok()
        val shown = db.playlists.playlists().first().ok()
        assertEquals("Later", shown.first().name)
        assertEquals(6, shown.first().songCount)
        assertEquals(5, shown.first().covers.size)
        assertEquals(true, db.playlists.rename(second, "   ") is AppResult.Failure)
        assertEquals(true, db.playlists.create("x".repeat(101)) is AppResult.Failure)
        db.playlists.delete(second).ok()
        assertNull(db.playlists.playlist(second).first().ok())
        assertEquals(AppResult.Failure(AppError.NotFound), db.playlists.rename(second, "Gone"))
    }

    @Test
    fun theHistoryHasOneRowPerSongAndKeepsTheNewest500() = runBlocking {
        repeat(PlayHistoryRepository.MAX_SONGS + 5) {
            db.now += 1
            db.history.record(db.song("s$it")).ok()
        }
        db.now += 1
        db.history.record(db.song("s100")).ok()
        val played = db.history.recentlyPlayed().first().ok()
        assertEquals(PlayHistoryRepository.MAX_SONGS, played.size)
        assertEquals("s100", played.first().song.id.value)
        assertEquals(2, played.first().playCount)
        assertEquals("s5", played.last().song.id.value)
        assertEquals("the songs that fell out left no row", PlayHistoryRepository.MAX_SONGS, db.count("song"))
        assertEquals(3, db.history.recentlyPlayed(3).first().ok().size)
    }

    @Test
    fun aPlayTakenOutAndPutBackKeepsItsCountAndPlace() = runBlocking {
        val a = db.song("a")
        repeat(3) { db.history.record(a).ok() }
        db.now = 5_000
        db.history.record(db.song("b")).ok()
        val removed = db.history.remove(a.id).ok()!!
        assertEquals(3, removed.playCount)
        db.history.restore(removed).ok()
        val played = db.history.recentlyPlayed().first().ok()
        assertEquals(listOf("b" to 1, "a" to 3), played.map { it.song.id.value to it.playCount })
        db.favourites.add(a).ok()
        assertEquals(3, db.favourites.favourites().first().ok().single().playCount)
    }

    @Test
    fun everythingIsThereAfterReopeningTheDatabase() = runBlocking {
        db.database.close()
        db = LibraryTestDatabase(context, FILE)
        val id = playlistOf("a", "b", "c")
        db.playlists.move(id, SongId("c"), null).ok()
        db.favourites.add(db.song("b")).ok()
        db.history.record(db.song("a")).ok()
        db.database.close()
        db = LibraryTestDatabase(context, FILE)
        assertEquals("cab", order(id))
        assertEquals(listOf("b"), favouriteIds())
        assertEquals("a", db.history.recentlyPlayed().first().ok().single().song.id.value)
    }

    @Test
    fun aLibraryThatCantBeReadSaysSoAndEnds() = runBlocking {
        db.database.openHelper.writableDatabase.execSQL("DROP TABLE playlist_song")
        assertEquals(true, db.playlists.playlists().first() is AppResult.Failure)
        assertEquals("the rest still works", 0, db.favourites.favourites().first().ok().size)
    }

    private suspend fun playlistOf(vararg songs: String): PlaylistId {
        val id = db.playlists.create("Late").ok()
        songs.forEach { assertEquals(true, db.playlists.add(id, db.song(it)).ok()) }
        return id
    }

    private suspend fun order(id: PlaylistId) = db.playlists.playlist(id).first().ok()!!.songs.joinToString("") { it.id.value }

    private suspend fun positions(id: PlaylistId) =
        db.database.playlistDao().allPlaces().filter { it.playlistId == id.value }.map(PlaylistSongEntity::position)

    private suspend fun playlistNames() = db.playlists.playlists().first().ok().map { it.name }

    private suspend fun favouriteIds() = db.favourites.favourites().first().ok().map { it.song.id.value }

    private companion object {
        const val FILE = "library-test.db"
    }
}
