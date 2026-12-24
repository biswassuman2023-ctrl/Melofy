package com.opentune.app.ui.feature.nowplaying

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.ui.assertNear
import com.opentune.app.ui.colorAt
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The player's track line: its dot, touching it, and how it follows playback's own clock. */
@RunWith(AndroidJUnit4::class)
class SeekLineTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val song = SongId("song")
    private var progress by mutableStateOf(PlayerProgress(1.minutes, 4.minutes))
    private val sought = mutableListOf<Duration>()

    @Test
    fun theDotIsOnTheCurveWhereverTheSongIs() {
        var shown by mutableFloatStateOf(0f)
        var dark by mutableStateOf(true)
        var ink = Color.Unspecified
        composeRule.setContent {
            OpenTuneTheme(darkTheme = dark) {
                ink = OpenTuneTheme.colors.text
                Box(Modifier.background(if (dark) Color.Black else Color.White).testTag("line")) {
                    WavyTrackLine({ shown }, dragging = false, seekable = true, Modifier.width(320.dp))
                }
            }
        }
        for (isDark in listOf(true, false)) {
            dark = isDark
            for (at in listOf(0.02f, 0.25f, 0.4f, 0.5f, 0.75f, 0.98f)) {
                shown = at
                composeRule.waitForIdle()
                // The curve's ink is thin; a dot fills the places 3 dp above and below it too.
                val middle = 0.5f - trackWave(at) * (WaveRise / LineHeight)
                for (off in listOf(-3.dp, 0.dp, 3.dp)) assertNear(ink, composeRule.onNodeWithTag("line").colorAt(at, middle + off / LineHeight))
            }
        }
    }

    @Test
    fun tappingTheLineSeeksThere() {
        show()
        line().assertHeightIsAtLeast(48.dp)
        line().performTouchInput { down(along(0.75f)); up() }
        composeRule.runOnIdle { assertSought(3.minutes) }
    }

    @Test
    fun draggingSeeksOnceWhenTheFingerLifts() {
        show()
        line().performTouchInput {
            down(along(0.25f))
            for (at in listOf(0.3f, 0.4f, 0.5f)) moveTo(along(at))
        }
        composeRule.runOnIdle { assertTrue("sought $sought while dragging", sought.isEmpty()) }
        line().performTouchInput { up() }
        composeRule.runOnIdle { assertSought(2.minutes) }
    }

    @Test
    fun aSongOfUnknownLengthIgnoresTouches() {
        progress = PlayerProgress(30.seconds, null)
        show()
        line().performTouchInput { down(along(0.75f)); up() }
        composeRule.runOnIdle { assertTrue(sought.isEmpty()) }
    }

    @Test
    fun theDotFollowsPlaybacksClockBetweenItsReports() {
        var clock = PlaybackMoment(song, 1.minutes, advancing = true)
        var playing by mutableStateOf(true)
        var live: () -> Float = { 0f }
        composeRule.setContent { live = rememberLiveFraction(song, { progress }, { clock }, playing) }
        composeRule.waitForIdle()
        // Playback has reported nothing new, but its clock has moved on.
        clock = clock.copy(position = 2.minutes)
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle { assertEquals(0.5f, live(), 0.001f) }
        // Paused: read once more as it stops, then left alone.
        clock = clock.copy(position = 130.seconds, advancing = false)
        playing = false
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle { assertEquals(130f / 240f, live(), 0.001f) }
        // A seek while paused is followed as soon as playback reports it.
        clock = clock.copy(position = 24.seconds, jumps = 1)
        progress = PlayerProgress(24.seconds, 4.minutes)
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle { assertEquals(0.1f, live(), 0.001f) }
        // While the clock is on another song, what was reported is shown.
        clock = PlaybackMoment(SongId("other"), 3.minutes, advancing = true, jumps = 2)
        progress = PlayerProgress(1.minutes, 4.minutes)
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle { assertEquals(0.25f, live(), 0.001f) }
    }

    private fun show() = composeRule.setContent {
        OpenTuneTheme(darkTheme = true) { SeekRod(song, { progress }, { sought += it }, wavy = true) }
    }

    private fun line() = composeRule.onNodeWithContentDescription(composeRule.activity.getString(R.string.player_position))

    private fun TouchInjectionScope.along(fraction: Float): Offset {
        val gutter = PlayerGutter.toPx()
        return Offset(gutter + (width - 2 * gutter) * fraction, height / 2f)
    }

    /** One seek, to within a pixel of [expected]. */
    private fun assertSought(expected: Duration) {
        assertEquals("$sought", 1, sought.size)
        assertTrue("$sought", abs((sought.single() - expected).inWholeMilliseconds) < 1_000)
    }
}
