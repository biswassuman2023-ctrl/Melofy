package com.opentune.app.data.importing

import com.opentune.app.provider.api.LinkedTrack
import com.opentune.app.domain.model.PlaylistChoice
import com.opentune.app.domain.model.PlaylistCheck
import com.opentune.app.domain.model.PlaylistChanges
import com.opentune.app.domain.model.CannotCheck
import com.opentune.app.core.common.result.AppResult
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppError
import com.opentune.app.data.library.LibraryTestDatabase
import com.opentune.app.data.library.ok
import com.opentune.app.data.repository.RoomSongIdentityRepository
import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.domain.model.LinkStage
import com.opentune.app.domain.model.LinkTask
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.ProviderSettingsRepository
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.testing.LinkedPlaylists
import com.opentune.app.testing.LinkedPlaylists.Companion.LINK
import com.opentune.app.testing.LinkedPlaylists.Companion.track
import com.opentune.app.testing.LinkedPlaylists.Companion.unavailable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Playlists from links on the real Room; the pages are [LinkedPlaylists]' own. */
@RunWith(AndroidJUnit4::class)
class LinkImportTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var library = LibraryTestDatabase(context)
    private val source = LinkedPlaylists()
    private val settings = object : ProviderSettingsRepository {
        override val settings = MutableStateFlow<Map<ProviderId, ProviderSetting>>(emptyMap())
        override suspend fun save(id: ProviderId, setting: ProviderSetting) {
            settings.value += id to setting
        }
    }
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var imports = repository()

    private fun repository() = RoomLinkImportRepository(
        library.store, ProviderRegistry(setOf(source), settings), RoomSongIdentityRepository(library.database.songIdentityDao()), scope, Dispatchers.IO,
    ).apply { pause = Duration.ZERO }

    @After
    fun tearDown() {
        scope.cancel()
        library.database.close()
        context.deleteDatabase(FILE)
    }

    @Test
    fun playlistsOfEverySizeComeWholeAndInOrder() = runBlocking {
        for (size in listOf(1, 100, 101, 300)) {
            source.tracks = List(size) { track(it) }
            source.asked.clear()
            val ready = open(LINK.replace("0001", "size$size"))
            assertEquals(LinkStage.READY, ready.stage)
            assertEquals(size, ready.songs.read)
            assertEquals("every page, and none twice", (1..(size + 99) / 100).toList(), source.asked.toList())
            val songs = songs(save(ready))
            assertEquals(source.tracks.map { it.title }, songs.map { it.title })
        }
        // The same songs keep one identity across playlists.
        assertEquals(300, library.count("song"))
        assertEquals(300, library.count("song_identity"))
    }

    @Test
    fun anEmptyPlaylistIsReadyWithNothingToAdd() = runBlocking {
        val ready = open()
        assertEquals(LinkStage.READY, ready.stage)
        assertEquals(0, ready.songs.available)
        assertEquals(0, library.count("playlist"))
    }

    @Test
    fun fiveThousandSongsAreKeptOutOfWhatTheScreenGets() = runBlocking {
        source.tracks = List(5_000) { track(it) }
        lateinit var ready: LinkImport
        val reading = measureTime { ready = open() }
        assertEquals(5_000, ready.songs.available)
        assertTrue("all of it", !ready.songs.cutShort)
        assertEquals(LinkImport.FIRST, ready.first.size)
        lateinit var done: LinkImport
        val saving = measureTime { done = save(ready) }
        Log.i("MelofyMeasure", "5000 songs from a link: read $reading, saved $saving")
        assertEquals(5_000, library.count("playlist_song"))
        assertEquals("Song 4999", songs(done).last().title)
        assertTrue(done.first.isEmpty())
    }

    @Test
    fun aPlaylistLongerThanFiveThousandIsCutAndSaysSo() = runBlocking {
        source.tracks = List(5_120) { track(it) }
        val ready = open()
        assertEquals(LinkStage.READY, ready.stage)
        assertEquals(5_000, ready.songs.read)
        assertTrue(ready.songs.cutShort)
        assertEquals(5_120, ready.songs.total)
    }

    @Test
    fun repeatsAndUnavailableSongsAreCountedAndTheRestKeepsItsOrder() = runBlocking {
        source.tracks = listOf(track(1), unavailable("Gone A"), track(2), track(1), unavailable("Gone B"), track(3), track(2))
        source.head = source.head.copy(songCount = 9)
        val ready = open()
        assertEquals(listOf(7, 3, 2, 2, 2), ready.songs.run { listOf(read, available, unavailable, repeats, hidden) })
        val done = save(ready)
        assertEquals(listOf("Song 1", "Song 2", "Song 3"), songs(done).map { it.title })
        assertEquals("still told afterwards", listOf("Gone A", "Gone B"), done.missing.map { it.title })
        val song = songs(done).first()
        assertEquals("Artist 1", song.artists.single().name)
        assertEquals(121.seconds, song.duration)
        assertEquals("youtube", song.refs.single().providerId.value)
    }

    @Test
    fun aLaterPageThatFailsLeavesWhatWasReadAndGoesOnFromThere() = runBlocking {
        source.tracks = List(350) { track(it) }
        source.trouble = { page -> AppError.Network.takeIf { page == 3 } }
        imports.open(LINK)
        idle()
        assertEquals(LinkProblem.OFFLINE to LinkTask.READING, imports.work.value.run { problem to during })
        val partly = all().single()
        assertEquals(LinkStage.READING, partly.stage)
        assertEquals(200, partly.songs.read)
        assertEquals(350, partly.songs.total)
        source.trouble = { null }
        source.asked.clear()
        imports.goOn(partly.id)
        idle()
        assertEquals("nothing is read again", listOf(3, 4), source.asked.toList())
        assertEquals(350, songs(save(all().single())).size)
    }

    @Test
    fun partOfAPlaylistCanBeKept() = runBlocking {
        source.tracks = List(350) { track(it) }
        source.trouble = { page -> AppError.Network.takeIf { page == 3 } }
        imports.open(LINK)
        idle()
        val done = save(all().single())
        assertEquals(200, songs(done).size)
        assertTrue("and it says it is a part", done.songs.cutShort)
    }

    @Test
    fun anExpiredWayOnStartsThePlaylistAgainOnce() = runBlocking {
        source.tracks = List(250) { track(it) }
        var refused = 0
        source.trouble = { page -> AppError.Unexpected("HTTP 400").takeIf { page == 3 && refused++ == 0 } }
        val ready = open()
        assertEquals(listOf(1, 2, 3, 1, 2, 3), source.asked.toList())
        assertEquals(250, ready.songs.available)
        assertEquals("no row is there twice", 0, ready.songs.repeats)
        assertEquals(source.tracks.map { it.title }, songs(save(ready)).map { it.title })
    }

    @Test
    fun aWayOnThatNeverWorksStopsInsteadOfTurningInCircles() = runBlocking {
        source.tracks = List(250) { track(it) }
        source.trouble = { page -> AppError.Unexpected("HTTP 400").takeIf { page == 2 } }
        imports.open(LINK)
        idle()
        assertEquals(listOf(1, 2, 1, 2), source.asked.toList())
        assertEquals(LinkProblem.SOURCE_ERROR, imports.work.value.problem)
        assertEquals(100, all().single().songs.available)
    }

    @Test
    fun closingMelofyWhileReadingLosesNothingAndNothingStartsByItself() = runBlocking {
        reopen()
        source.tracks = List(400) { track(it) }
        source.wait = 60
        imports.open(LINK)
        until { (all().singleOrNull()?.songs?.read ?: 0) >= 200 }
        reopen()
        val asked = source.asked.size
        delay(300)
        assertEquals("nothing goes on by itself", asked, source.asked.size)
        val left = all().single()
        assertEquals(LinkStage.READING, left.stage)
        assertTrue(left.songs.read >= 200)
        assertEquals(0, library.count("playlist"))
        imports.goOn(left.id)
        idle()
        val songs = songs(save(all().single()))
        assertEquals(source.tracks.map { it.title }, songs.map { it.title })
    }

    @Test
    fun closingMelofyWhileSavingLeavesNoHalfPlaylist() = runBlocking {
        reopen()
        source.tracks = List(3_000) { track(it) }
        val ready = open()
        imports.save(ready.id)
        until { imports.work.value.saved > 0 }
        reopen()
        assertEquals(0, library.count("playlist"))
        assertEquals(0, library.count("playlist_song"))
        assertEquals(LinkStage.READY, all().single().stage)
        assertEquals(3_000, songs(save(all().single())).size)
    }

    @Test
    fun theSameLinkGoesOnWhileUnfinishedAndIsNamedOnceItIsInTheLibrary() = runBlocking {
        source.tracks = List(3) { track(it) }
        val first = open()
        assertEquals("not read again", first.id, open("$LINK&feature=shared").id)
        assertEquals(listOf(1), source.asked.toList())
        save(first)
        imports.clear()
        val again = open()
        assertEquals("Night Drive", again.earlier)
        assertEquals("pressing twice makes one", 1, run { imports.save(again.id); imports.save(again.id); idle(); library.count("playlist") - 1 })
        library.playlists.delete(all().first { it.id == first.id }.playlist!!).ok()
        assertNull(all().first { it.id == first.id }.playlist)
        assertEquals("a deleted one isn't in the way", 1, library.count("playlist"))
    }

    @Test
    fun aLinkThatCantBeOpenedSaysWhyAndLeavesTheUnfinishedOneAlone() = runBlocking {
        source.tracks = List(3) { track(it) }
        val waiting = open()
        source.asked.clear()
        for ((text, problem) in listOf("hello" to LinkProblem.NOT_A_LINK, "https://example.com/playlist?list=PLmelofyTestPlaylist0001" to LinkProblem.OTHER_SITE)) {
            imports.open(text)
            idle()
            assertEquals(problem to LinkTask.OPENING, imports.work.value.run { this.problem to during })
        }
        assertTrue("nobody was asked", source.asked.isEmpty())
        for ((error, problem) in listOf(AppError.NotFound to LinkProblem.NOT_THERE, AppError.Network to LinkProblem.OFFLINE)) {
            source.trouble = { error }
            imports.open(OTHER)
            idle()
            assertEquals(problem, imports.work.value.problem)
        }
        settings.save(source.id, ProviderSetting(enabled = false, priority = 100))
        imports.open(OTHER)
        idle()
        assertEquals(LinkProblem.NO_SOURCE, imports.work.value.problem)
        assertEquals(waiting.id, all().single().id)
    }

    @Test
    fun cancellingForgetsItAndSpotifysListNeverShowsIt() = runBlocking {
        source.tracks = List(400) { track(it) }
        source.wait = 100
        imports.open(LINK)
        until { all().isNotEmpty() }
        val dao = library.database.playlistImportDao()
        assertTrue("the list of files' playlists", dao.fromFiles().isEmpty() && dao.fileCounts().isEmpty())
        imports.discard(all().single().id)
        idle()
        assertTrue(all().isEmpty())
        assertEquals(0, library.count("playlist_import_song"))
        val asked = source.asked.size
        delay(300)
        assertEquals(asked, source.asked.size)
    }

    @Test
    fun aVeryLongNameIsCutToWhatAPlaylistMayHave() = runBlocking {
        source.tracks = listOf(track(1))
        source.head = source.head.copy(title = "🎧".repeat(130))
        val done = save(open())
        assertEquals("🎧".repeat(100), library.playlists.playlist(done.playlist!!).first().ok()!!.playlist.name)
    }

    private suspend fun open(link: String = LINK): LinkImport {
        imports.open(link)
        idle()
        assertNull("${imports.work.value}", imports.work.value.problem)
        return all().first { it.stage != LinkStage.DONE }
    }

    private suspend fun save(import: LinkImport): LinkImport {
        imports.save(import.id)
        idle()
        assertEquals("${imports.work.value}", import.id, imports.work.value.finished)
        return all().first { it.id == import.id }.also {
            assertEquals(LinkStage.DONE, it.stage)
            assertNotNull(it.playlist)
        }
    }

    private suspend fun songs(import: LinkImport): List<Song> = library.playlists.playlist(PlaylistId(import.playlist!!.value)).first().ok()!!.songs

    private suspend fun all() = imports.imports.first().ok()

    private fun refresh() = RoomPlaylistRefreshRepository(
        library.store, ProviderRegistry(setOf(source), settings), RoomSongIdentityRepository(library.database.songIdentityDao()), scope, Dispatchers.IO,
    ).apply { pause = Duration.ZERO }

    private suspend fun RoomPlaylistRefreshRepository.changes(id: PlaylistId) = (check(id) as PlaylistCheck.Found).changes

    @Test
    fun aPlaylistIsComparedWithItsLinkAndOnlyWhatWasChosenChanges() = runBlocking {
        source.tracks = List(150) { track(it) }
        val done = save(open())
        val id = done.playlist!!
        val refresh = refresh()
        assertTrue(refresh.isImported(id).first())
        assertTrue("nothing changed", refresh.changes(id).isEmpty)

        // Here: a song of the user's own first, 1 taken out. There: 2 is gone, 3 can't be played, 500 is new in the middle, the rest upside down.
        val own = library.song("mine")
        library.playlists.add(id, own).ok()
        library.playlists.move(id, own.id, null).ok()
        library.playlists.remove(id, songs(done)[2].id).ok()
        val left = source.tracks.filter { it.title != "Song 2" }.map { if (it.title == "Song 3") LinkedTrack("Song 3", it.artist, null, song = null) else it }
        source.tracks = (left.take(100) + track(500) + left.drop(100)).reversed()
        source.asked.clear()
        val before = songs(done).map { it.title }
        val seen = mutableListOf<Int>()
        val changes = (refresh.check(id) { seen += it } as PlaylistCheck.Found).changes
        assertEquals("every page, once", listOf(1, 2), source.asked.toList())
        assertEquals(listOf(100, 150), seen)
        assertEquals(listOf("Song 500"), changes.added.map { it.title })
        assertEquals("only what is really gone", listOf("Song 2"), changes.gone.map { it.title })
        assertEquals(listOf(1, 1, 1), listOf(changes.ownSongs, changes.takenOut, changes.unavailable))
        assertTrue(changes.reordered)
        assertEquals("looking changes nothing", before, songs(done).map { it.title })

        refresh.apply(changes.token, PlaylistChoice()).ok()
        val after = songs(done).map { it.title }
        assertEquals("only the new song came", before, after - "Song 500")
        assertEquals("Song mine", after.first())
        assertTrue("one check is applied once", refresh.apply(changes.token, PlaylistChoice()) is AppResult.Failure)

        val declined = refresh.changes(id)
        assertEquals("what was declined is still told", listOf(0, 1, true), listOf(declined.addedCount, declined.goneCount, declined.reordered))
        // An edit between the check and the press is kept.
        library.playlists.add(id, library.song("late")).ok()
        refresh.apply(declined.token, PlaylistChoice(remove = true, reorder = true)).ok()
        val last = songs(done).map { it.title }
        assertEquals("Song mine", last.first())
        assertTrue("Song late" in last && "Song 3" in last && "Song 2" !in last && "Song 1" !in last)
        assertEquals(source.tracks.map { it.title }.filter { it != "Song 3" && it != "Song 1" }, last - setOf("Song mine", "Song late", "Song 3"))
        assertEquals(last.indices.toList(), library.database.playlistDao().places(id.value).map { it.position })
        assertTrue(refresh.changes(id).isEmpty)
        assertEquals("the import still tells what it is", 1, all().size)
    }

    @Test
    fun aSourceThatCannotBeReadToItsEndChangesNothing() = runBlocking {
        source.tracks = List(150) { track(it) }
        val id = save(open()).playlist!!
        val refresh = refresh()
        for ((error, why) in listOf(AppError.Network to CannotCheck.OFFLINE, AppError.NotFound to CannotCheck.NOT_THERE, AppError.Unexpected("x") to CannotCheck.SOURCE_ERROR)) {
            source.trouble = { page -> error.takeIf { page == 2 } }
            assertEquals(PlaylistCheck.Cannot(why), refresh.check(id))
        }
        source.trouble = { null }
        settings.save(source.id, ProviderSetting(enabled = false, priority = 100))
        assertEquals(PlaylistCheck.Cannot(CannotCheck.NO_SOURCE), refresh.check(id))
        val own = library.playlists.create("Mine").ok()
        assertEquals(PlaylistCheck.Cannot(CannotCheck.NOT_IMPORTED), refresh.check(own))
        imports.discard(all().single().id)
        assertEquals("a forgotten import can't be compared", PlaylistCheck.Cannot(CannotCheck.NOT_IMPORTED), refresh.check(id))
        assertEquals(150, library.count("playlist_song"))
    }

    @Test
    fun aVeryLongPlaylistIsComparedQuicklyAndNothingInItIsCalledGone() = runBlocking {
        source.tracks = List(5_000) { track(it) }
        val id = save(open()).playlist!!
        source.tracks = List(5_000) { track(it) }.drop(1) + track(9_000) + track(9_001)
        val refresh = refresh()
        lateinit var changes: PlaylistChanges
        val checking = measureTime { changes = refresh.changes(id) }
        assertTrue(changes.cutShort)
        assertEquals("the end wasn't read", 0, changes.goneCount)
        val applying = measureTime { refresh.apply(changes.token, PlaylistChoice()).ok() }
        Log.i("MelofyMeasure", "5000 songs compared in $checking, updated in $applying")
        assertEquals(5_000 + changes.addedCount, library.count("playlist_song"))
    }

    /** As if Melofy's process had ended: what ran stops where it is, and a new one opens the same file. */
    private suspend fun reopen() {
        scope.coroutineContext[Job]!!.cancelAndJoin()
        library.database.close()
        library = LibraryTestDatabase(context, FILE)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        imports = repository()
    }

    /** Until the last thing asked for has ended. It starts on another thread, so a moment is given to it first. */
    private suspend fun idle() {
        delay(60)
        until { imports.work.value.task == null }
    }

    private suspend fun until(condition: suspend () -> Boolean) = withTimeout(40.seconds) { while (!condition()) delay(20) }

    private companion object {
        const val FILE = "link-import-test.db"
        const val OTHER = "https://music.youtube.com/playlist?list=PLmelofyTestPlaylist0002"
    }
}
