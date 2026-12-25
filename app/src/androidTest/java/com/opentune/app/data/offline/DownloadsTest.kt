package com.opentune.app.data.offline

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.data.library.LibraryTestDatabase
import com.opentune.app.data.library.ok
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.remote.createHttpClient
import com.opentune.app.data.remote.networkJson
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.DownloadMark
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProblem
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.provider.api.OfflineCapability
import com.opentune.app.provider.api.OfflineSource
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.StreamInfo
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.testing.InMemoryPlaybackSettings
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The real downloads, Room and files, with a source and an HTTP answer of the test's own. */
@RunWith(AndroidJUnit4::class)
class DownloadsTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val library = LibraryTestDatabase(context)
    private val folder = File(context.cacheDir, "test-downloads/${UUID.randomUUID()}")
    private val files = DownloadFiles(folder)
    private val source = KeepingSource()
    private val other = ScriptedPlaybackProvider()
    private val registry = PlaybackProviderRegistry(setOf<PlaybackProvider>(source, other), com.opentune.app.playback.testing.InMemoryPlaybackSettings())
    private val settings = InMemoryPlaybackSettings()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val scheduled = CopyOnWriteArrayList<Boolean>()
    private var metered = false

    private val bytes = ByteArray(SIZE) { (it * 31).toByte() }
    private val ranges = CopyOnWriteArrayList<String?>()

    /** Breaks off after this many bytes, once. */
    private var breakAfter: Long? = null
    private var answer: (Interceptor.Chain) -> Response? = { null }
    private val http = createHttpClient(OkHttp.create { addInterceptor(::respond) }, networkJson())

    private val runner = DownloadRunner(library.database, registry, files, http, { metered }, settings, Dispatchers.IO)
    private val downloads = RoomDownloadsRepository(
        library.store, registry, runner, files, { now, _ -> scheduled += now }, settings, { metered }, { emptyFlow() }, scope, Dispatchers.IO,
    )

    @After
    fun tearDown() {
        scope.cancel()
        http.close()
        library.database.close()
        folder.deleteRecursively()
    }

    @Test
    fun aSongIsFetchedWholeAndFoundAgain() = runBlocking {
        val song = own("a")
        assertEquals(DownloadMark.POSSIBLE, downloads.mark(song.id).first())
        downloads.keep(song).ok()
        assertEquals("the user asked", listOf(true), scheduled)
        assertEquals(DownloadMark.WAITING, downloads.mark(song.id).first())
        assertNull("not before it is all there", downloads.file(song.id))
        assertEquals(DownloadRunner.Ended.DONE, runner.run())
        assertArrayEquals(bytes, downloads.file(song.id)!!.readBytes())
        val shown = downloads.downloads().first().ok().single()
        assertEquals(DownloadState.DONE to bytes.size.toLong(), shown.state to shown.bytes)
        assertEquals(DownloadMark.DONE, downloads.mark(song.id).first())
        assertTrue(downloads.available.first())
        assertNull("nothing is being fetched now", downloads.progress.value)
    }

    @Test
    fun aSongOfASourceThatDoesNotAllowItIsRefused() = runBlocking {
        val song = library.song("y")
        assertEquals(DownloadMark.IMPOSSIBLE, downloads.mark(song.id).first())
        assertEquals(AppResult.Failure(AppError.NotFound), downloads.keep(song))
        assertEquals(0, library.count("download"))
        assertEquals("nothing is left in the library either", 0, library.count("song"))
        assertTrue(scheduled.isEmpty() && ranges.isEmpty())
    }

    @Test
    fun anInterruptedFileGoesOnWhereItStopped() = runBlocking {
        val song = own("a")
        breakAfter = 4_000_000
        downloads.keep(song).ok()
        runner.run()
        assertArrayEquals(bytes, downloads.file(song.id)!!.readBytes())
        assertNull(ranges[0])
        assertTrue("asked for the rest: $ranges", ranges[1].orEmpty().startsWith("bytes=") && ranges[1] != "bytes=0-")
        assertEquals(1, folder.listFiles()!!.size)
    }

    @Test
    fun aSourceThatMayChangeItsFileIsAskedForAllOfItWithItsHeaders() = runBlocking {
        val song = own("a")
        source.resumable = false
        source.headers = mapOf("X-Asked-By" to "source")
        val sent = CopyOnWriteArrayList<String?>()
        answer = { chain -> null.also { sent += chain.request().header("X-Asked-By") } }
        breakAfter = 4_000_000
        downloads.keep(song).ok()
        runner.run()
        assertArrayEquals(bytes, downloads.file(song.id)!!.readBytes())
        assertEquals("never continued", listOf(null, null), ranges.toList())
        assertEquals(listOf("source", "source"), sent.toList())
    }

    @Test
    fun inPiecesItComesWholeAndABrokenPieceGoesOn() = runBlocking {
        val song = own("a")
        source.resumable = false
        source.piece = 2_000_000
        breakAfter = 1_500_000
        downloads.keep(song).ok()
        assertEquals(DownloadRunner.Ended.DONE, runner.run())
        assertArrayEquals(bytes, downloads.file(song.id)!!.readBytes())
        assertEquals("bytes=0-1999999", ranges[0])
        assertEquals("begun only once: $ranges", 1, ranges.count { it!!.startsWith("bytes=0-") })
        assertTrue("$ranges", ranges.size in 3..4)
    }

    @Test
    fun askedForPiecesAServerMaySendAllOfIt() = runBlocking {
        val song = own("a")
        source.piece = 2_000_000
        answer = { chain -> whole(chain) }
        downloads.keep(song).ok()
        runner.run()
        assertArrayEquals(bytes, downloads.file(song.id)!!.readBytes())
        assertEquals(1, ranges.size)
    }

    @Test
    fun aServerWithoutRangesSendsItAllAgain() = runBlocking {
        val song = own("a")
        breakAfter = 4_000_000
        answer = { chain -> if (chain.request().header("Range") != null) whole(chain) else null }
        downloads.keep(song).ok()
        runner.run()
        assertArrayEquals(bytes, downloads.file(song.id)!!.readBytes())
    }

    @Test
    fun aRefusalInTextIsNeverSavedAsMusic() = runBlocking {
        val song = own("a")
        answer = { chain -> whole(chain, "{\"error\":1}".toByteArray(), "application/json") }
        downloads.keep(song).ok()
        runner.run()
        assertEquals(DownloadProblem.REFUSED, downloads.downloads().first().ok().single().problem)
        assertEquals(DownloadMark.FAILED, downloads.mark(song.id).first())
        assertNull(downloads.file(song.id))
        assertTrue(folder.listFiles().isNullOrEmpty())
        answer = { null }
        downloads.keep(song).ok()
        runner.run()
        assertEquals("asked for again", DownloadMark.DONE, downloads.mark(song.id).first())
    }

    @Test
    fun aMissingSongFailsAndTheNextOneGoesOn() = runBlocking {
        val first = own("gone")
        source.missing += "gone"
        downloads.keep(first).ok()
        library.now++
        downloads.keep(own("b")).ok()
        assertEquals(DownloadRunner.Ended.DONE, runner.run())
        assertEquals(DownloadProblem.NOT_THERE, downloads.downloads().first().ok().first { it.song.id == first.id }.problem)
        assertNotNull(downloads.file(SongId("b")))
    }

    @Test
    fun oneSongThatNeverComesDoesNotHoldUpTheOthers() = runBlocking {
        val first = own("a")
        downloads.keep(first).ok()
        listOf("b", "c").forEach { library.now++; downloads.keep(own(it)).ok() }
        answer = { chain -> if (chain.request().url.toString().contains("/a")) throw java.io.IOException("broken") else null }
        assertEquals("the first is tried again later", DownloadRunner.Ended.LATER, runner.run())
        listOf("b", "c").forEach { assertNotNull(it, downloads.file(SongId(it))) }
        assertEquals(DownloadMark.WAITING, downloads.mark(first.id).first())
        answer = { null }
        assertEquals(DownloadRunner.Ended.DONE, runner.run())
        assertNotNull(downloads.file(first.id))
    }

    @Test
    fun withoutAConnectionItStaysWaitingAndIsTriedLater() = runBlocking {
        val song = own("a")
        source.offline = true
        downloads.keep(song).ok()
        assertEquals(DownloadRunner.Ended.LATER, runner.run())
        assertEquals(DownloadMark.WAITING, downloads.mark(song.id).first())
        assertFalse(runner.isRunning())
        source.offline = false
        runner.run()
        assertEquals(DownloadMark.DONE, downloads.mark(song.id).first())
    }

    @Test
    fun mobileDataIsUsedOnlyWhenTheUserAllowsIt() = runBlocking {
        val song = own("a")
        metered = true
        downloads.keep(song).ok()
        assertEquals(DownloadRunner.Ended.LATER, runner.run())
        assertTrue("nothing was asked", ranges.isEmpty())
        settings.update { PlaybackSettings(downloadOnMobile = true) }
        assertEquals(DownloadRunner.Ended.DONE, runner.run())
        assertNotNull(downloads.file(song.id))
    }

    @Test
    fun removingASongDeletesItsFileAndLeavesNothingBehind() = runBlocking {
        val song = own("a")
        downloads.keep(song).ok()
        runner.run()
        downloads.remove(song.id).ok()
        assertEquals(DownloadMark.POSSIBLE, downloads.mark(song.id).first())
        assertTrue(folder.listFiles().isNullOrEmpty())
        listOf("download", "download_owner", "song").forEach { assertEquals(it, 0, library.count(it)) }
    }

    @Test
    fun aSongRemovedWhileItIsFetchedIsNotKept() = runBlocking {
        val song = own("a")
        val gate = java.util.concurrent.CountDownLatch(1)
        answer = { chain -> null.also { gate.await() } }
        downloads.keep(song).ok()
        val run = async(Dispatchers.IO) { runner.run() }
        while (ranges.isEmpty()) kotlinx.coroutines.delay(20)
        downloads.remove(song.id).ok()
        gate.countDown()
        assertEquals(DownloadRunner.Ended.DONE, withTimeout(20_000) { run.await() })
        downloads.removeAll().ok() // sweeps
        assertTrue("${folder.list()?.toList()}", folder.listFiles().isNullOrEmpty())
        assertEquals(0, library.count("download"))
    }

    @Test
    fun aKeptPlaylistFollowsItsSongs() = runBlocking {
        val id = library.playlists.create("Late", own("a")).ok()
        val playlist = DownloadOwner.Playlist(id)
        library.playlists.add(id, library.song("y")).ok()
        assertEquals(ListDownload(kept = false, possible = 1, done = 0), downloads.list(playlist).first())
        downloads.keep(playlist).ok()
        downloads.start()
        runner.run()
        assertEquals(ListDownload(kept = true, possible = 1, done = 1), downloads.list(playlist).first())
        // A song added later comes too.
        library.playlists.add(id, own("b")).ok()
        until { library.count("download") == 2 }
        runner.run()
        assertNotNull(downloads.file(SongId("b")))
        // One kept for itself as well stays when the list lets it go; the other leaves.
        downloads.keep(own("b")).ok()
        library.playlists.remove(id, SongId("a")).ok()
        library.playlists.remove(id, SongId("b")).ok()
        until { library.count("download") == 1 }
        until { downloads.file(SongId("a")) == null }
        assertNotNull(downloads.file(SongId("b")))
    }

    @Test
    fun aSongTakenOffThePhoneStaysOffThoughItsListIsKept() = runBlocking {
        listOf("a", "b").forEach { library.favourites.add(own(it)).ok() }
        downloads.keep(DownloadOwner.Favourites).ok()
        runner.run()
        downloads.remove(SongId("a")).ok()
        assertNull(downloads.file(SongId("a")))
        downloads.start()
        library.favourites.add(own("c")).ok()
        until { downloads.mark(SongId("c")).first() == DownloadMark.WAITING }
        assertEquals(DownloadMark.POSSIBLE, downloads.mark(SongId("a")).first())
        assertEquals(setOf("b", "c"), downloads.downloads().map { read -> read.getOrNull()!!.map { it.song.id.value }.toSet() }.first())
        // Asking for the whole list again brings it back.
        downloads.keep(DownloadOwner.Favourites).ok()
        assertEquals(DownloadMark.WAITING, downloads.mark(SongId("a")).first())
    }

    @Test
    fun aDownloadKeepsItsSongInTheLibrary() = runBlocking {
        val song = own("a")
        library.favourites.add(song).ok()
        downloads.keep(song).ok()
        library.favourites.remove(song.id).ok()
        assertEquals(1, library.count("song"))
        downloads.removeAll().ok()
        assertEquals(0, library.count("song"))
    }

    @Test
    fun startingAgainFetchesAFileThatIsGoneAndDeletesStrangers() = runBlocking {
        val song = own("a")
        downloads.keep(song).ok()
        runner.run()
        downloads.file(song.id)!!.delete()
        File(folder, "stranger.mp3").writeText("x")
        scheduled.clear()
        downloads.start()
        until { scheduled.isNotEmpty() }
        assertEquals("nobody asked just now", listOf(false), scheduled.take(1))
        assertEquals(DownloadMark.WAITING, downloads.mark(song.id).first())
        assertTrue(folder.listFiles().isNullOrEmpty())
    }

    private suspend fun own(id: String): SongDetails {
        library.database.songIdentityDao().insert(SongIdentityEntity(id, source.id.value, id))
        return LibraryTestDatabase.details(id)
    }

    private suspend fun until(condition: suspend () -> Boolean) = withTimeout(15_000) { while (!condition()) kotlinx.coroutines.delay(30) }

    private fun respond(chain: Interceptor.Chain): Response {
        ranges += chain.request().header("Range")
        answer(chain)?.let { return it }
        val (from, to) = chain.request().header("Range")?.removePrefix("bytes=")?.split("-").let { it?.get(0)?.toInt() to it?.get(1)?.toIntOrNull() }
        val end = minOf(to?.plus(1) ?: bytes.size, bytes.size)
        val rest = bytes.copyOfRange(from ?: 0, end)
        val limit = breakAfter.also { breakAfter = null }
        val body = if (limit == null) rest.toResponseBody(MUSIC) else breaking(rest, limit).asResponseBody(MUSIC, rest.size.toLong())
        return base(chain).code(if (from == null) 200 else 206).body(body)
            .header("Content-Type", "audio/flac").header("Content-Length", "${rest.size}")
            .apply { if (from != null) header("Content-Range", "bytes $from-${end - 1}/${bytes.size}") }.build()
    }

    private fun whole(chain: Interceptor.Chain, what: ByteArray = bytes, type: String = "audio/flac") =
        base(chain).code(200).body(what.toResponseBody(type.toMediaType())).header("Content-Type", type).header("Content-Length", "${what.size}").build()

    private fun base(chain: Interceptor.Chain) = Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("test")

    private fun breaking(content: ByteArray, after: Long) = object : ForwardingSource(Buffer().write(content)) {
        private var sent = 0L
        override fun read(sink: Buffer, byteCount: Long): Long {
            if (sent >= after) throw java.io.IOException("the connection broke")
            return super.read(sink, minOf(byteCount, after - sent)).also { sent += it }
        }
    }.buffer()

    /** A source like the user's own server. */
    private class KeepingSource : PlaybackProvider, OfflineCapability {
        override val id = ProviderId("keeps")
        override val displayName = "Keeps"
        val missing = mutableSetOf<String>()
        var offline = false
        var resumable = true
        var headers = emptyMap<String, String>()
        var piece: Long? = null
        override suspend fun checkHealth() = ProviderHealth.Available
        override fun canPlay(ref: ProviderRef) = ref.providerId == id
        override suspend fun resolve(ref: ProviderRef, quality: AudioQuality): AppResult<StreamInfo> = AppResult.Failure(AppError.NotFound)
        override suspend fun offline(ref: ProviderRef): AppResult<OfflineSource> = when {
            offline -> AppResult.Failure(AppError.Network)
            ref.externalId in missing -> AppResult.Failure(AppError.NotFound)
            else -> AppResult.Success(OfflineSource("https://music.test/${ref.externalId}", "flac", SIZE.toLong(), resumable, headers, piece))
        }
    }

    private companion object {
        val MUSIC = "audio/flac".toMediaType()

        /** Well over the megabyte that Ktor may hold unread, and drops, when a connection breaks. */
        const val SIZE = 5_000_000
    }
}
