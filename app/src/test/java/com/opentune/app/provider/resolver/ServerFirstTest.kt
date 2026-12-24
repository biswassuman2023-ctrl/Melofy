package com.opentune.app.provider.resolver

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.provider.resolver.matching.TrackMatcher
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.InMemoryPlaybackSettings
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import com.opentune.app.testing.InMemorySongMatchRepository
import com.opentune.app.testing.MutableClock
import com.opentune.app.testing.ref
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a song plays from the user's own server, and above all when it doesn't. */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerFirstTest {

    private val onServer = ref(SERVER, "key/1")
    private val clock = MutableClock()
    private val server = FakePlaybackProvider(SERVER)
    private var catalog = ScriptedCatalog.answering(SERVER, FallbackSong.same(onServer))
    private val matches = InMemorySongMatchRepository(mutableMapOf(FallbackSong.id to setOf(FallbackSong.ownRef)))
    private val settings = InMemoryPlaybackSettings()
    private val use = InMemoryPlaybackProviderSettingsRepository(emptyMap())
    private val first by lazy {
        ServerFirst(
            settings,
            PlaybackProviderRegistry(setOf(server, FallbackSong.alpha()), use),
            ProviderRegistry(setOf(catalog), InMemoryProviderSettingsRepository(emptyMap())),
            matches, StreamCache(clock), clock,
        )
    }

    private suspend fun prefer() = settings.update { it.copy(preferOwnServer = true) }
    private suspend fun find(request: StreamRequest = FallbackSong.request) = first.find(request, AudioQuality.HIGH)

    @Test
    fun `nobody is asked while it is off or the server isn't used for playing`() = runTest {
        assertNull(find())
        prefer()
        use.save(onServer.providerId, ProviderSetting(enabled = false, priority = 100))
        assertNull(find())
        assertEquals(0, catalog.queries.size + server.resolveCalls.size)
    }

    @Test
    fun `the same recording plays from the server, and is remembered`() = runTest {
        prefer()
        val found = checkNotNull(find())
        assertEquals(onServer, found.ref)
        assertEquals(ResolvedVia.Preferred, found.via)
        assertNotNull(find())
        assertEquals("searched once", 1, catalog.queries.size)
        assertEquals(listOf(onServer), matches.matchesFor(FallbackSong.id, TrackMatcher.VERSION).map { it.ref })
    }

    @Test
    fun `nothing doubtful is ever taken`() = runTest {
        prefer()
        val song = FallbackSong.same(onServer)
        fun other(change: CatalogSong.() -> CatalogSong) = listOf(song.change())
        val wrong = mapOf(
            "live" to other { copy(title = "Hold On (Live at Wembley)") },
            "a live album" to other { copy(album = AlbumCredit("Live at Wembley")) },
            "remix" to other { copy(title = "Hold On (Night Remix)") },
            "acoustic" to other { copy(title = "Hold On - Acoustic") },
            "a similar name" to other { copy(title = "Hold Me") },
            "another artist" to other { copy(artists = listOf(ArtistCredit("Bo Reed"))) },
            "another length" to other { copy(duration = 230.seconds) },
            "no length" to other { copy(duration = null) },
            "two that fit alike" to listOf(song, song.copy(ref = ref(SERVER, "key/2"))),
            "nothing" to emptyList(),
        )
        for ((what, songs) in wrong) {
            catalog.answer = { AppResult.Success(CatalogSearchPage(songs = songs)) }
            clock.advance(31.minutes)
            val before = catalog.queries.size
            assertNull(what, find())
            assertTrue("$what was looked for", catalog.queries.size > before)
        }
        assertEquals("nor played", 0, server.resolveCalls.size)
    }

    @Test
    fun `different ISRCs are different recordings, equal ones the same`() = runTest {
        prefer()
        val request = FallbackSong.request.copy(match = MatchMetadata("Hold On", listOf("Ada Lane"), "Northern", 200.seconds, "GBAYE0601498"))
        catalog.answer = { AppResult.Success(CatalogSearchPage(songs = listOf(FallbackSong.same(onServer).copy(isrc = "USRC17607839")))) }
        assertNull(find(request))
        clock.advance(31.minutes)
        catalog.answer = { AppResult.Success(CatalogSearchPage(songs = listOf(FallbackSong.same(onServer).copy(isrc = "GBAYE0601498", album = null)))) }
        assertNotNull(find(request))
    }

    @Test
    fun `a song that isn't there is looked for again only after half an hour`() = runTest {
        prefer()
        catalog.answer = { AppResult.Success(CatalogSearchPage()) }
        assertNull(find())
        val asked = catalog.queries.size
        assertNull(find())
        assertEquals(asked, catalog.queries.size)
        clock.advance(31.minutes)
        assertNull(find())
        assertTrue(catalog.queries.size > asked)
    }

    @Test
    fun `a server that is away delays one song by five seconds at most, and then none for a minute`() = runTest {
        prefer()
        catalog.searchDelay = 60.seconds
        assertNull(find())
        assertEquals(5_000L, currentTime)
        assertNull(find())
        assertEquals("the next song doesn't wait", 5_000L, currentTime)
        catalog.searchDelay = 0.seconds
        clock.advance(61.seconds)
        assertNotNull(find())
    }

    @Test
    fun `an unreachable server keeps what was matched, a missing song loses it`() = runTest {
        prefer()
        matches.save(SongMatch(FallbackSong.id, onServer, 0.95, TrackMatcher.VERSION, clock.instant()))
        server.defaultResult = { AppResult.Failure(AppError.Network) }
        assertNull(find())
        assertEquals(1, matches.matchesFor(FallbackSong.id, TrackMatcher.VERSION).size)
        clock.advance(61.seconds)
        server.defaultResult = { AppResult.Failure(AppError.NotFound) }
        catalog.answer = { AppResult.Success(CatalogSearchPage()) }
        assertNull(find())
        assertEquals(0, matches.matchesFor(FallbackSong.id, TrackMatcher.VERSION).size)
    }

    @Test
    fun `a song that has a place on the server needs no search, nor any details`() = runTest {
        prefer()
        assertEquals(onServer, find(StreamRequest(FallbackSong.id, listOf(FallbackSong.ownRef, onServer), null))?.ref)
        assertNull("without details nothing can be compared", find(StreamRequest(FallbackSong.id, listOf(FallbackSong.ownRef), null)))
        assertEquals(0, catalog.queries.size)
    }

    @Test
    fun `a file that wouldn't open is left alone, and a song already playing goes on when the choice changes`() = runTest {
        prefer()
        assertNotNull(find())
        first.failed(FallbackSong.id, onServer, away = false)
        assertNull(find())
        settings.update { it.copy(preferOwnServer = false) }
        assertTrue(first.again(onServer, AudioQuality.HIGH) is StreamResolution.Resolved)
        server.defaultResult = { AppResult.Failure(AppError.Network) }
        first.failed(FallbackSong.id, onServer, away = true)
        assertTrue(first.again(onServer, AudioQuality.HIGH) is StreamResolution.Unavailable)
    }

    private companion object {
        const val SERVER = "opensubsonic"
    }
}
