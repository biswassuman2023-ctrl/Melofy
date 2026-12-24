package com.opentune.app.ui.feature.lyrics

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.Lyrics
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.testing.LyricsFixtures
import com.opentune.app.ui.feature.nowplaying.NowPlayingActions
import com.opentune.app.ui.feature.nowplaying.NowPlayingScreen
import com.opentune.app.ui.feature.nowplaying.PlayerSheetState
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The player's line of lyrics and the lyrics themselves, drawn from plain values. */
@RunWith(AndroidJUnit4::class)
class LyricsScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val bus = SongId("bus")
    private var player by mutableStateOf(song(bus, "Night Bus Home"))
    private var state by mutableStateOf(ready(LyricsFixtures.lines))
    private var position by mutableStateOf(1.minutes)
    private val asked = mutableListOf<String>()

    @Test
    fun thePlayersLineFollowsTheSongAndOpensTheLyrics() {
        show()
        line("I keep every light").assertIsDisplayed()
        position = 66.seconds
        line("that I couldn’t hold").performClick()
        composeRule.onNode(isScreen(text(R.string.lyrics_pane))).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.player_volume)).assertDoesNotExist()
        Espresso.pressBack()
        composeRule.onNode(isScreen(text(R.string.lyrics_pane))).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(text(R.string.player_volume)).assertIsDisplayed()
    }

    @Test
    fun pullingTheLineUpOpensTheLyricsAndPullingTheirHeadDownClosesThem() {
        show()
        line("I keep every light").performTouchInput { swipeUp(startY = centerY, endY = centerY - 500f) }
        composeRule.onNode(isScreen(text(R.string.lyrics_pane))).assertIsDisplayed()
        composeRule.onNodeWithText("Low Signal").performTouchInput { swipeDown(startY = centerY, endY = centerY + 500f) }
        composeRule.onNode(isScreen(text(R.string.lyrics_pane))).assertDoesNotExist()
    }

    @Test
    fun withoutWordsThereIsNoLineAndWithoutTimesItReadsLyrics() {
        // While lyrics are on, the player's foot always has its Lyrics button; the line above the
        // seek bar comes only with words, and reads "Lyrics" when nothing is being sung.
        state = LyricsUiState(bus, LyricsStage.NotFound)
        show()
        composeRule.onAllNodesWithContentDescription(text(R.string.lyrics_pane), substring = true).assertCountEquals(1)
        state = ready(LyricsFixtures.plain)
        composeRule.onAllNodesWithContentDescription(text(R.string.lyrics_pane)).assertCountEquals(2)
        state = ready(LyricsFixtures.lines).copy(songId = SongId("another"))
        composeRule.onAllNodesWithContentDescription(text(R.string.lyrics_pane), substring = true).assertCountEquals(1)
    }

    @Test
    fun moreOpensTheLyricsUnlessTheyAreOff() {
        state = LyricsUiState(bus, LyricsStage.NotFound)
        show()
        openFromMore()
        composeRule.onNodeWithText(text(R.string.lyrics_none)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.lyrics_close)).performClick()
        state = LyricsUiState(bus, LyricsStage.Off)
        composeRule.onNodeWithContentDescription(text(R.string.player_more)).performClick()
        composeRule.onNodeWithText(text(R.string.lyrics_pane)).assertDoesNotExist()
    }

    @Test
    fun theLineBeingSungIsNamedAndPressingAnotherJumpsThere() {
        openLyrics()
        sung("I keep every light").assertIsDisplayed()
        position = 70.seconds
        sung("Stay on the water").assertIsDisplayed()
        words("stay on the line").assertHasClickAction().performClick()
        assertEquals(listOf("seek 1m 15s"), asked)
    }

    @Test
    fun theWordsMovedLaterAreAlsoJumpedToLater() {
        state = state.copy(offset = 300.milliseconds)
        openLyrics()
        words("that I couldn’t hold").performClick()
        assertEquals(listOf("seek 1m 5.3s"), asked)
    }

    @Test
    fun scrollingStopsFollowingUntilBackToNow() {
        player = player.copy(activity = PlayerActivity.PAUSED)
        openLyrics()
        composeRule.onNodeWithTag(LYRICS_LIST).performTouchInput { swipeUp() }
        composeRule.onNodeWithText(text(R.string.lyrics_back_to_now)).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText(text(R.string.lyrics_back_to_now)).assertDoesNotExist()
        sung("I keep every light").assertIsDisplayed()
    }

    @Test
    fun wordsWithoutTimesAreOnlyRead() {
        openLyrics(LyricsFixtures.plain)
        words("The last bus out").assertIsDisplayed().assertHasNoClickAction()
        composeRule.onNodeWithContentDescription(text(R.string.lyrics_timing)).assertDoesNotExist()
        composeRule.onNodeWithTag(LYRICS_LIST).performScrollToNode(hasText("Lyrics from LRCLIB"))
        composeRule.onNodeWithText("Lyrics from LRCLIB").assertIsDisplayed()
    }

    @Test
    fun theSourceAndWhoAddedTheWordsAreNamed() {
        openLyrics(LyricsFixtures.words)
        composeRule.onNodeWithTag(LYRICS_LIST).performScrollToNode(hasText("Lyrics from Unison"))
        composeRule.onNodeWithText("Lyrics from Unison").assertHasClickAction()
        composeRule.onNodeWithText("Added by Ada").assertHasClickAction()
    }

    @Test
    fun theTimingCanBeMovedAndPutBack() {
        openLyrics()
        composeRule.onNodeWithContentDescription(text(R.string.lyrics_timing)).assert(says("hidden")).performClick()
        composeRule.onNodeWithText(text(R.string.lyrics_timing_reset)).assertDoesNotExist()
        composeRule.onNodeWithText(text(R.string.lyrics_later)).performClick()
        composeRule.onNodeWithText(text(R.string.lyrics_sooner)).performClick()
        state = state.copy(offset = (-400).milliseconds)
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.lyrics_timing_sooner, "0.4")).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.lyrics_timing_reset)).performClick()
        assertEquals(listOf("shift 100ms", "shift -100ms", "shift 0s"), asked)
    }

    @Test
    fun whileLookingAndWithoutWordsItSaysSo() {
        openLyrics()
        state = LyricsUiState(bus, LyricsStage.Loading)
        composeRule.onNodeWithText(text(R.string.lyrics_finding)).assertIsDisplayed()
        state = LyricsUiState(bus, LyricsStage.Instrumental)
        composeRule.onNodeWithText(text(R.string.lyrics_instrumental)).assertIsDisplayed()
        state = LyricsUiState(bus, LyricsStage.Unreachable)
        composeRule.onNodeWithText(text(R.string.search_try_again)).performClick()
        assertEquals(listOf("retry"), asked)
    }

    @Test
    fun itStaysOpenForTheNextSongButNeverShowsTheLastOnesWords() {
        openLyrics()
        player = song(SongId("hollow"), "Hollow")
        composeRule.onNodeWithText("Hollow").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.lyrics_finding)).assertIsDisplayed()
        words("I keep every light").assertDoesNotExist()
    }

    @Test
    fun theControlsPlayFromTheLyrics() {
        openLyrics()
        listOf(R.string.player_pause, R.string.player_next, R.string.player_previous).forEach {
            composeRule.onNodeWithContentDescription(text(it)).performClick()
        }
        assertEquals(listOf("play", "next", "previous"), asked)
    }

    @Test
    fun withVeryLargeTextTheLyricsCanStillBeReachedAndRead() {
        composeRule.setContent { DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { Content(EffectsPolicy()) } }
        openFromMore()
        sung("I keep every light").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.player_pause)).assertIsDisplayed()
    }

    @Test
    fun turnedOnItsSideTheWordsStandBesideTheSong() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) { Content(EffectsPolicy()) }
        }
        openFromMore()
        val half = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.center.x
        val pause = composeRule.onNodeWithContentDescription(text(R.string.player_pause)).assertIsDisplayed().fetchSemanticsNode()
        val now = sung("I keep every light").assertIsDisplayed().fetchSemanticsNode()
        assertTrue("controls at the start", pause.boundsInRoot.right < half)
        assertTrue("words after them", now.boundsInRoot.left > pause.boundsInRoot.right)
    }

    @Test
    fun withLessMotionItWorksTheSame() {
        openLyrics(LyricsFixtures.words, EffectsPolicy(lessMotion = true))
        sung("I keep every light").assertIsDisplayed()
        position = 70.seconds
        sung("Stay on the water").assertIsDisplayed()
    }

    private fun openLyrics(lyrics: Lyrics = LyricsFixtures.lines, effects: EffectsPolicy = EffectsPolicy()) {
        state = state.copy(stage = LyricsStage.Ready(lyrics))
        show(effects)
        openFromMore()
    }

    private fun openFromMore() {
        val more = composeRule.onNodeWithContentDescription(text(R.string.player_more))
        runCatching { more.performScrollTo() }
        more.performClick()
        composeRule.onNodeWithText(text(R.string.lyrics_pane)).performClick()
        composeRule.onNode(isScreen(text(R.string.lyrics_pane))).assertIsDisplayed()
    }

    private fun show(effects: EffectsPolicy = EffectsPolicy()) = composeRule.setContent { Content(effects) }

    @Composable
    private fun Content(effects: EffectsPolicy) = OpenTuneTheme(darkTheme = true, effects = effects) {
        NowPlayingScreen(
            player = player,
            progress = { PlayerProgress(position, 4.minutes) },
            light = null,
            output = null,
            actions = NowPlayingActions(
                onClose = { asked += "close" },
                onTogglePlay = { asked += "play" },
                onPrevious = { asked += "previous" },
                onNext = { asked += "next" },
                onShuffle = { asked += "shuffle" },
                onRepeat = { asked += "repeat" },
                onSeek = { asked += "seek $it" },
                onOutput = { asked += "output" },
                onSearchArtist = { asked += "search $it" },
                onClearQueue = { asked += "clear" },
                onVolume = { },
            ),
            sheet = PlayerSheetState(open = true),
            lyrics = state,
            volume = 0.5f,
            lyricsActions = LyricsActions(
                moment = { PlaybackMoment(player.song?.id, position) },
                onRetry = { asked += "retry" },
                onShift = { by: Duration -> asked += "shift $by" },
            ),
        )
    }

    private fun song(id: SongId, title: String) =
        PlayerUiState(PlayerSong(id, title, "Low Signal", null, duration = 4.minutes), PlayerActivity.PLAYING, canSkipNext = true)

    private fun ready(lyrics: Lyrics) = LyricsUiState(bus, LyricsStage.Ready(lyrics))

    private fun line(words: String) = composeRule.onNodeWithContentDescription("${text(R.string.lyrics_pane)}, $words")

    private fun words(words: String) = composeRule.onNodeWithText(words)

    private fun sung(words: String) = words(words).assert(says(text(R.string.lyrics_line_now)))

    private fun says(words: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, words)

    private fun text(id: Int) = composeRule.activity.getString(id)
}
