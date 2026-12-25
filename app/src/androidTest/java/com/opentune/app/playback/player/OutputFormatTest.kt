package com.opentune.app.playback.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.sound.PlayingFormat
import com.opentune.app.playback.sound.readPlayingFormat
import com.opentune.app.playback.source.SongStreamDataSource
import com.opentune.app.playback.source.StreamOrigin
import com.opentune.app.playback.source.StreamSizes
import com.opentune.app.playback.testing.FakeHttpUpstream
import com.opentune.app.playback.testing.ScriptedPlaybackProvider
import com.opentune.app.playback.testing.TestFlac
import com.opentune.app.playback.testing.TestWav
import com.opentune.app.playback.testing.resolverFor
import com.opentune.app.playback.testing.streamAt
import com.opentune.app.provider.opensubsonic.AndroidFlacDecoder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What Melofy's player really hands to Android, read from Android's own track, with generated sound. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class OutputFormatTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val provider = ScriptedPlaybackProvider(onResolve = { _, _ -> streamAt(URL) })
    private val upstream = FakeHttpUpstream()
    private val sizes = StreamSizes()
    private val song = Song(SongId("a"), "Tone", emptyList(), null, null, null, setOf(provider.ref()))
    private val encoding = AtomicReference<Int?>()
    private val format = AtomicReference<PlayingFormat?>()
    private val error = AtomicReference<PlaybackException?>()
    private val ready = CountDownLatch(1)
    private val ended = CountDownLatch(1)
    private var startedAt = 0L
    private var endedAt = 0L
    private lateinit var player: ExoPlayer

    @After
    fun tearDown() = onMain { if (::player.isInitialized) player.release() }

    @Test
    fun sixteenBitOutputStaysSixteenBitEvenForHighResolutionSound() {
        play(TestWav.tone24Bit(1_500), OutputFormat.PCM_16)
        assertEquals(C.ENCODING_PCM_16BIT, encoding.get())
    }

    @Test
    fun floatOutputReachesAndroidForHighResolutionSound() {
        play(TestWav.tone24Bit(1_500), OutputFormat.FLOAT_32)
        assertEquals(C.ENCODING_PCM_FLOAT, encoding.get())
    }

    /** Float isn't a better source: 16-bit sound stays 16-bit, and plays. */
    @Test
    fun floatOutputLeavesSixteenBitSoundAsItIs() {
        play(TestWav.tone(1_500), OutputFormat.FLOAT_32)
        assertEquals(C.ENCODING_PCM_16BIT, encoding.get())
    }

    @Test
    fun theFormatIsTheFilesOwnNotTheOutputs() {
        play(TestWav.tone24Bit(1_500), OutputFormat.PCM_16)
        val read = checkNotNull(format.get())
        assertEquals("PCM", read.codec)
        assertTrue(read.lossless)
        assertEquals(24, read.bitDepth)
        assertEquals(48_000, read.sampleRate)
        // 48,000 × 24 bits, and a 44-byte header.
        assertEquals(1_152_000.0, checkNotNull(read.bitrate).toDouble(), 1_000.0)
    }

    @Test
    fun aRealFlacFileIsReadAsWhatItIs() {
        assumeTrue("Before Android 8.1 a phone may have no FLAC decoder", AndroidFlacDecoder().isThere())
        play(TestFlac.tone(1_500, sampleRate = 96_000, bits = 24), OutputFormat.FLOAT_32)
        val read = checkNotNull(format.get())
        assertEquals("FLAC", read.codec)
        assertTrue(read.lossless)
        assertEquals(24, read.bitDepth)
        assertEquals(96_000, read.sampleRate)
        // Stored as it is: 96,000 x 24 bits, and a little for each block.
        assertEquals(2_304_000.0, checkNotNull(read.bitrate).toDouble(), 20_000.0)
        assertEquals(StreamOrigin(AudioQuality.HIGH, from = "Scripted"), read.origin)
    }

    @Test
    fun aSixteenBitFlacFileIsSixteenBit() {
        assumeTrue("Before Android 8.1 a phone may have no FLAC decoder", AndroidFlacDecoder().isThere())
        play(TestFlac.tone(1_500, sampleRate = 44_100, bits = 16), OutputFormat.PCM_16)
        assertEquals(listOf("FLAC", 16, 44_100), checkNotNull(format.get()).run { listOf(codec, bitDepth, sampleRate) })
    }

    @Test
    fun longSilenceIsShortenedOnlyWhenAsked() {
        val full = playedMillis(TestWav.toneWithSilence(toneMs = 1_000, silenceMs = 6_000), skip = false)
        assertTrue("played $full ms of 8000", full > 7_000)
    }

    @Test
    fun skippingShortensLongSilence() {
        val skipped = playedMillis(TestWav.toneWithSilence(toneMs = 1_000, silenceMs = 6_000), skip = true)
        assertTrue("played $skipped ms of 8000", skipped < 6_000)
    }

    /** A rest in the music, half a second long, is part of it. */
    @Test
    fun skippingKeepsShortRests() {
        val played = playedMillis(TestWav.toneWithSilence(toneMs = 2_000, silenceMs = 500), skip = true)
        assertTrue("played $played ms of 4500", played > 4_000)
    }

    private fun playedMillis(wav: ByteArray, skip: Boolean): Long {
        play(wav, OutputFormat.PCM_16, skip)
        return endedAt - startedAt
    }

    private fun play(wav: ByteArray, output: OutputFormat, skip: Boolean = false) {
        upstream.content[URL] = wav
        val factory = SongStreamDataSource.Factory(resolverFor(provider).first, upstream, sizes = sizes)
        onMain {
            player = PlayerFactory(instrumentation.targetContext, factory).create(output)
            player.skipSilenceEnabled = skip
            player.addAnalyticsListener(object : AnalyticsListener {
                override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
                    encoding.set(audioTrackConfig.encoding)
                }
            })
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) format.set(player.readPlayingFormat(sizes))
                    if (state == Player.STATE_READY) ready.countDown()
                    if (state == Player.STATE_ENDED) {
                        endedAt = SystemClock.elapsedRealtime()
                        ended.countDown()
                    }
                }

                override fun onPlayerError(playbackError: PlaybackException) {
                    error.set(playbackError)
                    ended.countDown()
                }
            })
            player.setMediaItem(song.toMediaItem())
            player.prepare()
        }
        assertTrue("never ready", ready.await(10, TimeUnit.SECONDS))
        startedAt = SystemClock.elapsedRealtime()
        onMain { player.play() }
        assertTrue("playback did not end", ended.await(20, TimeUnit.SECONDS))
        assertNull(error.get())
    }

    private fun onMain(block: () -> Unit) = instrumentation.runOnMainSync(block)

    private companion object {
        const val URL = "https://cdn.test/a"
    }
}
