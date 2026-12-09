package com.opentune.app.playback.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.AlbumCredit
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.PlaybackFailure
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.matchMetadata
import com.opentune.app.playback.source.SongStreamDataSource
import com.opentune.app.playback.source.SongUri
import com.opentune.app.playback.source.playbackFailure
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.playback.testing.resolverFor
import com.opentune.app.playback.testing.streamAt
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real ExoPlayer, real 3A resolver, synthetic provider and generated WAV audio (no network). */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PlayerPlaybackTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val provider = ScriptedPlaybackProvider()
    private val upstream = FakeHttpUpstream()
    private val song = Song(
        id = SongId("song-a"), title = "Tone", artists = emptyList(), album = null,
        duration = null, artwork = null, refs = setOf(provider.ref()),
    )
    private lateinit var player: ExoPlayer
    private val ended = CountDownLatch(1)
    private val ready = CountDownLatch(1)
    private val error = AtomicReference<PlaybackException?>()

    @Before
    fun setUp() {
        val factory = SongStreamDataSource.Factory(resolverFor(provider).first, upstream)
        onMain {
            player = PlayerFactory(instrumentation.targetContext, factory).create()
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) ready.countDown()
                    if (state == Player.STATE_ENDED) ended.countDown()
                }
                override fun onPlayerError(playbackError: PlaybackException) {
                    error.set(playbackError)
                    ended.countDown()
                }
            })
        }
    }

    @After
    fun tearDown() = onMain { player.release() }

    @Test
    fun playsGeneratedToneToTheEnd() {
        upstream.content["https://cdn.test/a"] = TestWav.tone(durationMs = 1_000)
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }

        start()

        assertTrue("playback did not end", ended.await(15, TimeUnit.SECONDS))
        assertNull(error.get())
        assertEquals(1, provider.resolveCount)
        onMain {
            assertEquals("song-a", player.currentMediaItem?.mediaId)
            assertEquals(C.USAGE_MEDIA, player.audioAttributes.usage)
            assertEquals(C.AUDIO_CONTENT_TYPE_MUSIC, player.audioAttributes.contentType)
        }
    }

    @Test
    fun songWithMatchMetadataPlaysAndKeepsItInItsUri() {
        val described = song.copy(
            title = "紅蓮華 & \"Señorita\" #1?",
            artists = listOf(ArtistCredit("LiSA"), ArtistCredit("Guns N' Roses")),
            album = AlbumCredit("Hits / 100%"),
            duration = 1.seconds,
            isrc = "JPU901800082",
        )
        upstream.content["https://cdn.test/a"] = TestWav.tone(durationMs = 1_000)
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }

        onMain {
            player.setMediaItem(described.toMediaItem())
            player.prepare()
            player.play()
        }

        assertTrue("playback did not end", ended.await(15, TimeUnit.SECONDS))
        assertNull(error.get())
        assertEquals(1, provider.resolveCount)
        onMain {
            val uri = SongUri.parse(player.currentMediaItem?.localConfiguration?.uri.toString())
            assertEquals(described.matchMetadata(), uri?.match)
            assertEquals(described.refs.toList(), uri?.refs)
        }
    }

    @Test
    fun seekingReopensAtNewPositionWithoutResolvingAgain() {
        upstream.content["https://cdn.test/a"] = TestWav.tone(durationMs = 120_000) // longer than the default ~50 s buffer
        provider.onResolve = { _, _ -> streamAt("https://cdn.test/a") }

        start()
        assertTrue(ready.await(10, TimeUnit.SECONDS))
        onMain { player.seekTo(118_500) }

        assertTrue("playback did not end", ended.await(15, TimeUnit.SECONDS))
        assertNull(error.get())
        assertEquals(1, provider.resolveCount)
        assertTrue(upstream.openedSpecs.size >= 2)
        assertTrue(upstream.openedSpecs.drop(1).any { it.position > 0 })
    }

    @Test
    fun expiredStreamIsRefreshedDuringPlayback() {
        upstream.statusByUrl["https://cdn.test/old"] = 403
        upstream.content["https://cdn.test/new"] = TestWav.tone(durationMs = 500)
        provider.onResolve = { _, call -> streamAt(if (call == 1) "https://cdn.test/old" else "https://cdn.test/new") }

        start()

        assertTrue("playback did not end", ended.await(15, TimeUnit.SECONDS))
        assertNull(error.get())
        assertEquals(2, provider.resolveCount)
    }

    @Test
    fun unavailableSongFailsOnceWithItsReason() {
        provider.onResolve = { _, _ -> AppResult.Failure(AppError.NotFound) }

        start()

        assertTrue("no player error", ended.await(15, TimeUnit.SECONDS))
        val failure = error.get()?.playbackFailure()
        assertTrue("got ${error.get()}", failure is PlaybackFailure.AllSourcesFailed)
        assertEquals(1, provider.resolveCount)
        assertTrue(upstream.openedSpecs.isEmpty())
    }

    private fun start() = onMain {
        player.setMediaItem(song.toMediaItem())
        player.prepare()
        player.play()
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)
}
