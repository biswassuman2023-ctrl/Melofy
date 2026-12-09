package com.opentune.app.playback.player

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.data.repository.RoomSongMatchRepository
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SongMatch
import com.opentune.app.domain.repository.ProviderSettingsRepository
import com.opentune.app.playback.service.PlaybackServiceEvents
import com.opentune.app.playback.source.SongStreamDataSource
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.InMemoryPlaybackSettings
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.ServiceTestHarness.onMain
import com.opentune.app.playback.testing.ServiceTestHarness.waitUntil
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.playback.testing.streamAt
import com.opentune.app.provider.api.FallbackPlaybackCapability
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.registry.PlaybackProviderRegistry
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.provider.resolver.CatalogMatchFallback
import com.opentune.app.provider.resolver.FallbackConfig
import com.opentune.app.provider.resolver.PlaybackResolver
import com.opentune.app.provider.resolver.StreamCache
import com.opentune.app.provider.resolver.matching.TrackMatcher
import java.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import androidx.media3.exoplayer.ExoPlayer

/**
 * The 3E fallback and the 3F recovery together, on a real player: a song whose own source is gone
 * plays its saved match on another (fake) provider; a song with neither is skipped. No network.
 */
@RunWith(AndroidJUnit4::class)
class QueueFallbackPlaybackTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val own = ScriptedPlaybackProvider(ProviderId("test"))
    private val alternative = ScriptedPlaybackProvider(ProviderId("alt"))
    private val upstream = FakeHttpUpstream()
    private val events = PlaybackServiceEvents()
    private lateinit var database: OpenTuneDatabase
    private lateinit var player: ExoPlayer

    private class OptedIn(base: PlaybackProvider) : PlaybackProvider by base, FallbackPlaybackCapability

    private object NoCatalogSettings : ProviderSettingsRepository {
        override val settings = MutableStateFlow<Map<ProviderId, ProviderSetting>>(emptyMap())
        override suspend fun save(id: ProviderId, setting: ProviderSetting) = Unit
    }

    private fun song(id: String) = Song(SongId(id), "Song $id", emptyList(), null, null, null, setOf(own.ref(id)))

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, OpenTuneDatabase::class.java).build()
        val matches = RoomSongMatchRepository(database.songMatchDao())
        runBlocking {
            database.songIdentityDao().insert(SongIdentityEntity("matched", "test", "matched"))
            matches.save(SongMatch(SongId("matched"), alternative.ref("m1"), 0.95, TrackMatcher.VERSION, Clock.systemUTC().instant()))
        }
        own.onResolve = { ref, _ -> if (ref.externalId == "ok") streamAt("https://cdn.test/ok") else AppResult.Failure(AppError.NotFound) }
        alternative.onResolve = { _, _ -> streamAt("https://cdn.test/alt-m1") }
        upstream.content["https://cdn.test/ok"] = TestWav.tone(durationMs = 30_000)
        upstream.content["https://cdn.test/alt-m1"] = TestWav.tone(durationMs = 1_000)

        val registry = PlaybackProviderRegistry(setOf(own, OptedIn(alternative)), InMemoryPlaybackSettings())
        val cache = StreamCache(Clock.systemUTC())
        val fallback = CatalogMatchFallback(
            registry, ProviderRegistry(emptySet(), NoCatalogSettings), matches, cache, Clock.systemUTC(), FallbackConfig(),
        )
        val factory = SongStreamDataSource.Factory(PlaybackResolver(registry, cache, fallback), upstream)
        onMain {
            player = PlayerFactory(context, factory).create()
            player.addListener(FailedItemRecovery(player, events))
        }
    }

    @After
    fun tearDown() {
        onMain { player.release() }
        database.close()
    }

    @Test
    fun aSavedMatchPlaysAndASongWithNoSourceIsSkipped() {
        onMain {
            player.setMediaItems(listOf(song("matched"), song("gone"), song("ok")).map { it.toMediaItem() })
            player.prepare()
            player.play()
        }

        assertTrue("ok not reached", waitUntil(20_000) { onMain { player.isPlaying && player.currentMediaItem?.mediaId == "ok" } })
        assertTrue(upstream.openedSpecs.any { it.uri.toString() == "https://cdn.test/alt-m1" })
        assertEquals(SongId("gone"), events.lastProblem.value?.songId)
        assertEquals(PlaybackProblemKind.SONG_UNAVAILABLE, events.lastProblem.value?.kind)
    }
}
