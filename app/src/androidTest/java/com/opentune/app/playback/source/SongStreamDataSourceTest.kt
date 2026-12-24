package com.opentune.app.playback.source

import java.time.Clock
import com.opentune.app.provider.resolver.StreamResolution
import com.opentune.app.provider.resolver.StreamRequest
import com.opentune.app.provider.resolver.StreamCache
import com.opentune.app.provider.resolver.ResolvedVia
import com.opentune.app.provider.resolver.PreferredSource
import com.opentune.app.provider.resolver.PlaybackResolver
import com.opentune.app.provider.resolver.MatchFallback
import com.opentune.app.provider.api.StreamInfo
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.OWN_SERVER
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.TransferListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.resolverFor
import com.opentune.app.playback.testing.streamAt
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class SongStreamDataSourceTest {

    private val provider = ScriptedPlaybackProvider()
    private val resolverAndRegistry = resolverFor(provider)
    private val upstream = FakeHttpUpstream()
    private val dataSource = SongStreamDataSource(resolverAndRegistry.first, upstream)
    private val songUri = Uri.parse(SongUri(SongId("song-a"), listOf(provider.ref())).toUriString())
    private val audio = ByteArray(1_000) { it.toByte() }

    private fun serve(url: String, bytes: ByteArray = audio) = upstream.content.put(url, bytes)

    private fun spec(position: Long = 0, length: Long = C.LENGTH_UNSET.toLong()) =
        DataSpec.Builder().setUri(songUri).setPosition(position).setLength(length).build()

    private fun DataSource.readToEnd(): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(128)
        while (true) {
            val read = read(buffer, 0, buffer.size)
            if (read == C.RESULT_END_OF_INPUT) return out.toByteArray()
            out.write(buffer, 0, read)
        }
    }

    @Test
    fun opensResolvedStreamAndReadsEveryByte() {
        serve("https://cdn.test/a")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a", mapOf("X-Token" to "t")) }
        val request = spec().withRequestHeaders(mapOf("X-Player" to "p"))

        assertEquals(audio.size.toLong(), dataSource.open(request))
        assertArrayEquals(audio, dataSource.readToEnd())

        val sent = upstream.openedSpecs.single()
        assertEquals("https://cdn.test/a", sent.uri.toString())
        assertEquals(mapOf("X-Player" to "p", "X-Token" to "t"), sent.httpRequestHeaders)
        assertEquals(songUri, dataSource.uri)
        assertEquals(listOf("audio/wav"), dataSource.responseHeaders["Content-Type"])
    }

    /** The player seeks by reopening the same source: a new quality there would be another file. */
    @Test
    fun theQualityIsChosenOnceForEachOpenedSongAndItsFileSizeIsKept() {
        serve("https://cdn.test/a")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }
        var wanted = AudioQuality.LOW
        val sizes = StreamSizes()
        val factory = SongStreamDataSource.Factory(resolverAndRegistry.first, upstream, { wanted }, sizes)
        val first = factory.createDataSource()
        first.open(spec())
        first.close()
        wanted = AudioQuality.HIGH
        resolverAndRegistry.first.invalidate(provider.ref())
        first.open(spec(position = 400))
        assertEquals(1_000L, sizes.of(SongId("song-a")))
        first.close()
        factory.createDataSource().open(spec())

        assertEquals(listOf(AudioQuality.LOW, AudioQuality.LOW, AudioQuality.HIGH), provider.asked.map { it.second })
    }

    @Test
    fun closeClearsUriAndHeadersAndClosesUpstream() {
        serve("https://cdn.test/a")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }
        dataSource.open(spec())

        dataSource.close()

        assertNull(dataSource.uri)
        assertTrue(dataSource.responseHeaders.isEmpty())
        assertEquals(0, upstream.openSources.get())
    }

    @Test
    fun openAtPositionKeepsPositionAndLength() {
        serve("https://cdn.test/a")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }

        assertEquals(50L, dataSource.open(spec(position = 100, length = 50)))

        assertArrayEquals(audio.copyOfRange(100, 150), dataSource.readToEnd())
        val sent = upstream.openedSpecs.single()
        assertEquals(100L, sent.position)
        assertEquals(50L, sent.length)
    }

    @Test
    fun reopeningUsesCachedStreamAndResumesFromRequestedPosition() {
        serve("https://cdn.test/a")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }
        dataSource.open(spec())
        dataSource.read(ByteArray(300), 0, 300)
        dataSource.close()

        dataSource.open(spec(position = 300))

        assertArrayEquals(audio.copyOfRange(300, audio.size), dataSource.readToEnd())
        assertEquals(1, provider.resolveCount)
        assertEquals(2, upstream.openedSpecs.size)
    }

    @Test
    fun forbiddenStreamIsRefreshedOnceAndFreshUrlIsUsed() {
        upstream.statusByUrl["https://cdn.test/old"] = 403
        serve("https://cdn.test/new")
        provider.onResolve = { _, call -> streamAt(if (call == 1) "https://cdn.test/old" else "https://cdn.test/new") }
        dataSource.open(spec())

        assertArrayEquals(audio, dataSource.readToEnd())
        assertEquals(2, provider.resolveCount)
        assertEquals(listOf("https://cdn.test/old", "https://cdn.test/new"), upstream.openedSpecs.map { it.uri.toString() })
    }

    @Test
    fun refreshKeepsPositionOfTheOriginalRequest() {
        upstream.statusByUrl["https://cdn.test/old"] = 410
        serve("https://cdn.test/new")
        provider.onResolve = { _, call -> streamAt(if (call == 1) "https://cdn.test/old" else "https://cdn.test/new") }

        dataSource.open(spec(position = 600))

        assertArrayEquals(audio.copyOfRange(600, audio.size), dataSource.readToEnd())
        assertEquals(600L, upstream.openedSpecs.last().position)
    }

    @Test
    fun originalErrorIsKeptWhenRefreshedUrlAlsoFails() {
        upstream.statusByUrl["https://cdn.test/old"] = 403
        upstream.statusByUrl["https://cdn.test/new"] = 410
        provider.onResolve = { _, call -> streamAt(if (call == 1) "https://cdn.test/old" else "https://cdn.test/new") }

        val error = openExpecting<InvalidResponseCodeException>()

        assertEquals(403, error.responseCode)
        assertEquals(410, (error.suppressed.single() as InvalidResponseCodeException).responseCode)
        assertEquals(2, provider.resolveCount)
        assertEquals(2, upstream.openedSpecs.size)
        dataSource.close()
        assertEquals(0, upstream.openSources.get())
    }

    @Test
    fun originalErrorIsKeptWhenRefreshFindsNoStream() {
        upstream.statusByUrl["https://cdn.test/old"] = 404
        provider.onResolve = { _, call ->
            if (call == 1) streamAt("https://cdn.test/old") else AppResult.Failure(AppError.NotFound)
        }

        val error = openExpecting<InvalidResponseCodeException>()

        assertEquals(404, error.responseCode)
        assertTrue(error.suppressed.single() is StreamUnavailableException)
        assertEquals(2, provider.resolveCount)
    }

    @Test
    fun otherHttpErrorsAreNotRefreshed() {
        upstream.statusByUrl["https://cdn.test/a"] = 500
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }

        val error = openExpecting<InvalidResponseCodeException>()

        assertEquals(500, error.responseCode)
        assertEquals(1, provider.resolveCount)
        assertEquals(false, StreamLoadErrorPolicy.isPermanent(error))
    }

    @Test
    fun songWithoutStreamFailsWithItsPlaybackFailure() {
        provider.onResolve = { _, _ -> AppResult.Failure(AppError.NotFound) }

        val error = openExpecting<StreamUnavailableException>()

        val failure = error.failure as PlaybackFailure.AllSourcesFailed
        assertEquals(provider.ref(), failure.attempts.single().ref)
        assertTrue(upstream.openedSpecs.isEmpty())
        assertTrue(StreamLoadErrorPolicy.isPermanent(error))
    }

    @Test
    fun nonSongUriIsRejected() {
        try {
            dataSource.open(DataSpec(Uri.parse("https://example.com/a.mp3")))
            fail("expected InvalidSongUriException")
        } catch (expected: InvalidSongUriException) {
            assertTrue(StreamLoadErrorPolicy.isPermanent(expected))
        }
        assertEquals(0, provider.resolveCount)
    }

    @Test
    fun interruptingTheLoaderCancelsResolutionAndProviderCall() {
        val started = CountDownLatch(1)
        val providerCancelled = CountDownLatch(1)
        provider.onResolve = { _, _ ->
            started.countDown()
            try {
                awaitCancellation()
            } finally {
                providerCancelled.countDown()
            }
        }
        val thrown = AtomicReference<Throwable?>()
        val loader = Thread { thrown.set(runCatching { dataSource.open(spec()) }.exceptionOrNull()) }

        loader.start()
        assertTrue(started.await(5, TimeUnit.SECONDS))
        loader.interrupt()
        loader.join(5_000)

        assertTrue(providerCancelled.await(5, TimeUnit.SECONDS))
        assertTrue("got ${thrown.get()}", thrown.get() is InterruptedIOException)
        assertTrue(upstream.openedSpecs.isEmpty())
        val health = runBlocking { resolverAndRegistry.second.providers.first().single().health }
        assertEquals(ProviderHealth.Unknown, health)
    }

    @Test
    fun transferListenerReceivesUpstreamTransferEvents() {
        serve("https://cdn.test/a")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }
        val starts = AtomicInteger()
        val bytes = AtomicInteger()
        dataSource.addTransferListener(object : TransferListener {
            override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
            override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
                starts.incrementAndGet()
            }
            override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, count: Int) {
                bytes.addAndGet(count)
            }
            override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
        })

        dataSource.open(spec())
        dataSource.readToEnd()
        dataSource.close()

        assertEquals(1, starts.get())
        assertEquals(audio.size, bytes.get())
    }

    @Test
    fun aSongOnThePhoneIsReadFromItsFileAndNothingIsResolved() {
        val file = File.createTempFile("kept", ".wav").apply { writeBytes(audio) }
        var lookups = 0
        val sizes = StreamSizes()
        val source = SongStreamDataSource(resolverAndRegistry.first, upstream, sizes = sizes, offline = { id ->
            lookups++
            file.takeIf { id == SongId("song-a") }
        })
        assertEquals(audio.size.toLong(), source.open(spec()))
        assertEquals(songUri, source.uri)
        assertArrayEquals(audio, source.readToEnd())
        source.close()
        source.open(spec(position = 400))
        assertArrayEquals(audio.copyOfRange(400, 1_000), source.readToEnd())
        source.close()
        assertEquals("a seek doesn't look again", 1, lookups)
        assertEquals(0, provider.resolveCount)

        // Removed while it plays: the song goes on as a stream.
        file.delete()
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/1") }
        serve("https://cdn.test/1")
        source.open(spec(position = 400))
        assertArrayEquals(audio.copyOfRange(400, 1_000), source.readToEnd())
        source.close()
        assertEquals(1, provider.resolveCount)
    }

    @Test(expected = IllegalStateException::class)
    fun readBeforeOpenFails() {
        dataSource.read(ByteArray(8), 0, 8)
    }

    @Test
    fun networkErrorsStayRetryableForThePlayer() {
        assertEquals(false, StreamLoadErrorPolicy.isPermanent(IOException("timeout")))
        assertTrue(StreamLoadErrorPolicy.isPermanent(IOException(StreamUnavailableException(PlaybackFailure.NoPlayableSource))))
    }

    private inline fun <reified E : IOException> openExpecting(): E {
        try {
            dataSource.open(spec())
        } catch (error: IOException) {
            if (error is E) return error
            throw AssertionError("expected ${E::class.simpleName}, got $error", error)
        }
        throw AssertionError("expected ${E::class.simpleName}, but open succeeded")
    }

    /** The user's own server, answering as told. */
    private inner class Server : PreferredSource {
        val ref = ProviderRef(OWN_SERVER, "key/1")
        var there = true
        var asked = 0
        val failures = mutableListOf<Boolean>()
        val songs get() = SongStreamDataSource(PlaybackResolver(resolverAndRegistry.second, StreamCache(Clock.systemUTC()), MatchFallback.None, this), upstream, sizes = sizes)
        val sizes = StreamSizes()
        private val found get() = StreamResolution.Resolved(ref, StreamInfo("https://server.test/1"), ResolvedVia.Preferred)

        override suspend fun find(request: StreamRequest, quality: AudioQuality): StreamResolution.Resolved? {
            asked++
            return found.takeIf { there }
        }
        override suspend fun again(ref: ProviderRef, quality: AudioQuality) = found
        override fun failed(songId: SongId, ref: ProviderRef, away: Boolean) {
            failures += away
        }
    }

    @Test
    fun aSongFoundOnThePreferredSourceStaysThereWhenItIsReopenedToSeek() {
        serve("https://server.test/1")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }
        val server = Server()
        val source = server.songs
        repeat(2) { time ->
            source.open(spec(position = 100L * time))
            source.close()
            server.there = false
        }
        assertEquals(listOf("https://server.test/1", "https://server.test/1"), upstream.openedSpecs.map { it.uri.toString() })
        assertEquals("looked for once", 1, server.asked)
        assertEquals("its own source isn't troubled", 0, provider.resolveCount)
        assertEquals(true, server.sizes.originOf(SongId("song-a"))?.onOwnServer)
    }

    @Test
    fun aSongThatBeganOnItsOwnSourceStaysThere() {
        serve("https://cdn.test/a")
        serve("https://server.test/1")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }
        val server = Server().apply { there = false }
        val source = server.songs
        source.open(spec())
        source.close()
        server.there = true
        source.open(spec(position = 500))
        assertEquals(listOf("https://cdn.test/a", "https://cdn.test/a"), upstream.openedSpecs.map { it.uri.toString() })
        assertEquals("Scripted" to false, server.sizes.originOf(SongId("song-a"))?.let { it.from to it.onOwnServer })
    }

    @Test
    fun aPreferredSourceThatCannotBeOpenedGivesWayAtOnce() {
        serve("https://cdn.test/a")
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }
        // Nothing is served at the server's address: it refuses with 404.
        val server = Server()
        assertEquals(audio.size.toLong(), server.songs.open(spec()))
        assertEquals("https://cdn.test/a", upstream.openedSpecs.last().uri.toString())
        assertEquals("it answered, so it isn't away", listOf(false), server.failures)
    }
}
