package com.opentune.app.playback.source

import com.opentune.app.core.network.NetworkMonitor
import com.opentune.app.domain.model.AudioQuality
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.model.SongId
import com.opentune.app.testing.InMemoryPlaybackSettings
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamQualityTest {

    private var now = Duration.ZERO
    private var metered = false
    private val automatic = AutomaticQuality { now }

    @Test
    fun `the choice for the connection in use is taken, each time a song is opened`() = runTest {
        val settings = InMemoryPlaybackSettings(PlaybackSettings(QualityChoice.HIGH, QualityChoice.LOW))
        val quality = ChosenStreamQuality(settings, NetworkMonitor { metered }, automatic)
        assertEquals(AudioQuality.HIGH, quality.choose())
        metered = true
        assertEquals(AudioQuality.LOW, quality.choose())
        settings.update { it.copy(mobileQuality = QualityChoice.MEDIUM) }
        assertEquals(AudioQuality.NORMAL, quality.choose())
        settings.update { it.copy(mobileQuality = QualityChoice.LOSSLESS) }
        assertEquals(AudioQuality.LOSSLESS, quality.choose())
        settings.update { it.copy(mobileQuality = QualityChoice.AUTOMATIC) }
        assertEquals(AudioQuality.NORMAL, quality.choose())
    }

    @Test
    fun `automatic is high, and medium where data is limited`() {
        assertEquals(AudioQuality.HIGH, automatic.quality(metered = false))
        assertEquals(AudioQuality.NORMAL, automatic.quality(metered = true))
    }

    @Test
    fun `one stop to load changes nothing, two close together take one step down`() {
        automatic.quality(metered = false)
        automatic.onStall()
        assertEquals(AudioQuality.HIGH, automatic.quality(metered = false))
        now += 30.seconds
        automatic.onStall()
        assertEquals(AudioQuality.NORMAL, automatic.quality(metered = false))
    }

    @Test
    fun `stops far apart don't count together`() {
        automatic.quality(metered = false)
        automatic.onStall()
        now += 3.minutes
        automatic.onStall()
        assertEquals(AudioQuality.HIGH, automatic.quality(metered = false))
    }

    @Test
    fun `it never goes below low, and comes back one step for every ten calm minutes`() {
        automatic.quality(metered = false)
        repeat(10) { automatic.onStall() }
        assertEquals(AudioQuality.LOW, automatic.quality(metered = false))
        now += 9.minutes
        assertEquals(AudioQuality.LOW, automatic.quality(metered = false))
        now += 1.minutes
        assertEquals(AudioQuality.NORMAL, automatic.quality(metered = false))
        assertEquals(AudioQuality.NORMAL, automatic.quality(metered = false))
        now += 10.minutes
        assertEquals(AudioQuality.HIGH, automatic.quality(metered = false))
    }

    @Test
    fun `limited data has one step fewer, and changing connection starts afresh`() {
        automatic.quality(metered = true)
        repeat(10) { automatic.onStall() }
        assertEquals(AudioQuality.LOW, automatic.quality(metered = true))
        assertEquals(AudioQuality.HIGH, automatic.quality(metered = false))
    }

    @Test
    fun `file sizes are kept for the last few songs only`() {
        val sizes = StreamSizes()
        (1..9).forEach { sizes.opened(SongId("s$it"), it * 100L) }
        assertNull(sizes.of(SongId("s1")))
        assertEquals(200L, sizes.of(SongId("s2")))
        sizes.opened(SongId("s9"), 5L)
        assertEquals(5L, sizes.of(SongId("s9")))
    }
}
