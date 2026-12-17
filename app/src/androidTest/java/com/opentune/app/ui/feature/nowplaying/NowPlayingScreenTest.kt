package com.opentune.app.ui.feature.nowplaying

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.LayoutDirection
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.controller.RepeatMode
import com.opentune.app.playback.output.OutputDevice
import com.opentune.app.playback.output.OutputKind
import com.opentune.app.playback.sound.PlaybackSound
import com.opentune.app.playback.sound.PlayingFormat
import com.opentune.app.playback.sound.SleepAt
import com.opentune.app.playback.sound.SleepTimer
import com.opentune.app.testing.FakeSongSaving
import com.opentune.app.ui.feature.player.PlayerActivity
import com.opentune.app.ui.feature.player.PlayerProgress
import com.opentune.app.ui.feature.player.PlayerSong
import com.opentune.app.ui.feature.player.PlayerUiState
import com.opentune.app.ui.feature.player.UpNext
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import java.text.NumberFormat
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The full player, drawn from plain values: every control, state and menu. */
@RunWith(AndroidJUnit4::class)
class NowPlayingScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val song = PlayerSong(SongId("bus"), "Night Bus Home", "Low Signal", null, album = "Static Hours", duration = 4.minutes)
    private val playing = PlayerUiState(
        song = song,
        activity = PlayerActivity.PLAYING,
        canSkipNext = true,
        upNext = UpNext.Next("Hollow", "Idris", null),
    )
    private var player by mutableStateOf(playing)
    private var output by mutableStateOf<OutputDevice?>(OutputDevice(OutputKind.BLUETOOTH, "Pixel Buds"))
    private var progress by mutableStateOf(PlayerProgress(1.minutes, 4.minutes))
    private val pressed = mutableListOf<String>()
    private val saving = FakeSongSaving("bus" to false)
    private var withSaving = true

    @Test
    fun everyControlReachesThePlayer() {
        show()
        click(R.string.player_close)
        click(R.string.player_pause)
        click(R.string.player_previous)
        click(R.string.player_next)
        click(R.string.player_shuffle)
        click(R.string.player_repeat)
        composeRule.onNodeWithContentDescription("Playing on Pixel Buds. Change device").performScrollTo().performClick()
        assertEquals(listOf("close", "play", "previous", "next", "shuffle", "repeat", "output"), pressed)
    }

    @Test
    fun theControlsAreTheirSpecifiedSizes() {
        show()
        size(R.string.player_pause, 76)
        size(R.string.player_previous, 60)
        size(R.string.player_next, 60)
        size(R.string.player_shuffle, 48)
        size(R.string.player_repeat, 48)
        size(R.string.player_more, 48)
    }

    @Test
    fun shuffleAndRepeatSayWhetherTheyAreOn() {
        show()
        node(R.string.player_shuffle).assert(state("off"))
        node(R.string.player_repeat).assert(state("off"))
        player = playing.copy(shuffle = true, repeat = RepeatMode.ALL)
        node(R.string.player_shuffle).assert(state("on"))
        node(R.string.player_repeat).assert(state("the queue"))
        player = playing.copy(repeat = RepeatMode.ONE)
        node(R.string.player_repeat).assert(state("this song"))
    }

    @Test
    fun nextIsDimmedOnTheLastSongButPreviousNeverIs() {
        show(playing.copy(canSkipNext = false, upNext = UpNext.LastSong))
        node(R.string.player_next).assertIsNotEnabled()
        node(R.string.player_previous).assertIsEnabled()
        composeRule.onNodeWithContentDescription("Last song").assertHasNoClickAction()
    }

    @Test
    fun aSongBeingFoundSaysSoAtOnceAndOffersPause() {
        show(playing.copy(activity = PlayerActivity.WAITING))
        composeRule.onNodeWithText("Finding the song…").assertIsDisplayed()
        node(R.string.player_pause).assertIsDisplayed()
    }

    @Test
    fun aStoppedSongSaysHowToGoOn() {
        show(playing.copy(activity = PlayerActivity.STOPPED))
        composeRule.onNodeWithText("Press play to retry").assertIsDisplayed()
        node(R.string.player_play).assertIsDisplayed()
    }

    @Test
    fun theNextSongIsOnlyShownAndNoGuessIsMadeWhileShuffled() {
        show()
        composeRule.onNodeWithContentDescription("Next: Hollow").assertHasNoClickAction()
        player = playing.copy(shuffle = true, upNext = UpNext.Shuffled(6))
        composeRule.onNodeWithContentDescription("Queue, shuffled, 6 songs").assertHasNoClickAction()
        composeRule.onAllNodesWithText("Hollow").assertCountEquals(0)
    }

    @Test
    fun withoutAndroidsPickerThereIsNoOutputButton() {
        output = null
        show()
        composeRule.onAllNodesWithContentDescription("Change device", substring = true).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Next: Hollow").assertIsDisplayed()
    }

    @Test
    fun theOutputButtonNamesWhatAndroidReports() {
        output = OutputDevice(OutputKind.PHONE)
        show()
        composeRule.onNodeWithContentDescription("Playing on This phone. Change device").assertIsDisplayed()
        output = OutputDevice(OutputKind.BLUETOOTH)
        composeRule.onNodeWithContentDescription("Playing on Bluetooth. Change device").assertIsDisplayed()
    }

    @Test
    fun theRodSeeksByTalkBackAndItsSteps() {
        show()
        val rod = node(R.string.player_position)
        rod.assert(state("1:00 of 4:00"))
        rod.performSemanticsAction(SemanticsActions.SetProgress) { it(0.5f) }
        val actions = rod.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeRule.runOnIdle { actions.first { it.label == text(R.string.player_forward_ten) }.action() }
        assertEquals(listOf("seek 2m", "seek 2m 10s"), pressed)
    }

    @Test
    fun aSongOfUnknownLengthCannotBeSought() {
        progress = PlayerProgress(30.seconds, null)
        show(playing.copy(song = song.copy(duration = null)))
        val rod = node(R.string.player_position)
        rod.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.SetProgress))
        rod.assert(state("0:30"))
    }

    @Test
    fun moreOffersSearchDetailsAndClear() {
        show()
        click(R.string.player_more)
        composeRule.onNodeWithText("Search for Low Signal").performClick()
        assertEquals(listOf("search Low Signal"), pressed)
    }

    @Test
    fun anUnknownArtistCannotBeSearchedFor() {
        show(playing.copy(song = song.copy(artist = null)))
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.player_song_details)).assertIsDisplayed()
        composeRule.onAllNodesWithText("Search for", substring = true).assertCountEquals(0)
    }

    @Test
    fun songDetailsLeaveOutWhatIsUnknown() {
        show(playing.copy(song = song.copy(album = null)))
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.player_song_details)).performClick()
        composeRule.onNodeWithText(text(R.string.details_title)).assertIsDisplayed()
        // The rod's times are silent, so this is the dialog's length.
        composeRule.onNodeWithText("4:00").assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.details_album)).assertCountEquals(0)
    }

    @Test
    fun songDetailsSayWhatTheFileReallyIsAndOnlyForThePlayingSong() {
        sound.report(PlayingFormat(song.id, "FLAC", lossless = true, bitrate = 912_400, sampleRate = 44_100, bitDepth = 16))
        show()
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.player_song_details)).performClick()
        val khz = NumberFormat.getNumberInstance().format(44.1)
        composeRule.onNodeWithText("FLAC, lossless, 16-bit, $khz kHz, about 912 kbps").assertIsDisplayed()
        sound.report(PlayingFormat(song.id, "Opus", lossless = false, bitrate = 134_600, sampleRate = 48_000, bitDepth = null))
        composeRule.onNodeWithText("Opus, 48 kHz, about 135 kbps").assertIsDisplayed()
        sound.report(PlayingFormat(SongId("another"), "Opus", lossless = false, bitrate = null, sampleRate = null, bitDepth = null))
        composeRule.onNodeWithText(text(R.string.details_format)).assertDoesNotExist()
    }

    @Test
    fun theSleepTimerIsSetShownAndTurnedOff() {
        show()
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.sleep_timer)).performClick()
        composeRule.onNodeWithText("30 minutes").performClick()
        assertEquals(30.0, checkNotNull(sound.sleepTimer.remaining()).toDouble(DurationUnit.MINUTES), 0.5)
        click(R.string.player_more)
        composeRule.onNodeWithText("Sleep timer: 30 minutes left").performClick()
        composeRule.onNodeWithText(text(R.string.sleep_end_of_song)).performClick()
        assertEquals(SleepAt.EndOfSong, sound.sleepTimer.state.value)
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.sleep_timer_end_of_song)).performClick()
        composeRule.onNodeWithText(text(R.string.sleep_turn_off)).performClick()
        assertEquals(null, sound.sleepTimer.state.value)
    }

    @Test
    fun clearingTheQueueAsksFirst() {
        show()
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.player_clear_queue)).performClick()
        composeRule.onNodeWithText(text(R.string.clear_queue_question)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.dialog_cancel)).performClick()
        assertEquals(emptyList<String>(), pressed)
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.player_clear_queue)).performClick()
        composeRule.onNodeWithText(text(R.string.clear_queue_confirm)).performClick()
        assertEquals(listOf("clear"), pressed)
    }

    @Test
    fun theStarSaysWhetherTheSongIsAFavouriteAndChangesIt() {
        show()
        node(R.string.favourite).assert(state("off")).assertIsDisplayed()
        size(R.string.favourite, 48)
        click(R.string.favourite)
        node(R.string.favourite).assert(state("on"))
        click(R.string.favourite)
        node(R.string.favourite).assert(state("off"))
        assertEquals(listOf("star bus true", "star bus false"), saving.done)
        // Its place: left of More, 8 from it.
        val star = node(R.string.favourite).fetchSemanticsNode()
        val more = node(R.string.player_more).fetchSemanticsNode().boundsInRoot
        assertEquals(8f * composeRule.density.density, more.left - star.boundsInRoot.right, 1.5f)
        assertEquals(more.center.y, star.boundsInRoot.center.y, 1.5f)
    }

    @Test
    fun anUnknownStarKeepsItsSpaceButIsNotShownAndANewSongShowsItsOwn() {
        saving.known.value = emptyMap()
        show()
        composeRule.onAllNodesWithContentDescription("Favourite").assertCountEquals(0)
        val more = node(R.string.player_more).fetchSemanticsNode().boundsInRoot
        val artist = composeRule.onNodeWithText("Low Signal").fetchSemanticsNode().boundsInRoot
        saving.known.value = mapOf("bus" to true, "hollow" to false)
        node(R.string.favourite).assert(state("on"))
        assertEquals(more, node(R.string.player_more).fetchSemanticsNode().boundsInRoot)
        assertEquals(artist, composeRule.onNodeWithText("Low Signal").fetchSemanticsNode().boundsInRoot)
        player = playing.copy(song = song.copy(id = SongId("hollow"), title = "Hollow"))
        node(R.string.favourite).assert(state("off"))
        player = playing.copy(song = song.copy(id = SongId("unknown"), title = "Undertow"))
        composeRule.onAllNodesWithContentDescription("Favourite").assertCountEquals(0)
    }

    @Test
    fun withNothingToSaveWithThereIsNoStar() {
        withSaving = false
        show()
        composeRule.onAllNodesWithContentDescription("Favourite", substring = true).assertCountEquals(0)
    }

    @Test
    fun moreKeepsTheSong() {
        show()
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.song_menu_add_favourite)).performClick()
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.song_menu_add_to_playlist)).performClick()
        saving.known.value = mapOf("bus" to true)
        click(R.string.player_more)
        composeRule.onNodeWithText(text(R.string.song_menu_remove_favourite)).performClick()
        assertEquals(listOf("favourite bus", "choose bus", "unfavourite bus"), saving.done)
    }

    @Test
    fun withVeryLargeTextEverythingCanStillBeReached() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) { Content(EffectsPolicy()) }
        }
        node(R.string.player_next).reach().assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Playing on Pixel Buds. Change device").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("next"), pressed)
    }

    @Test
    fun turnedOnItsSideTheCoverStandsBesideTheControls() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) { Content(EffectsPolicy()) }
        }
        // The square cover stands at the start edge on the waterline, where the rod lies, so its side
        // is the rod's height on the screen; the name and the glass sit beside it. (A bottom
        // navigation bar makes it smaller than 73% of the height, so the rod's row still fits.)
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        val waterline = node(R.string.player_position).fetchSemanticsNode().boundsInRoot.center.y - root.top
        val coverEnd = waterline / root.width
        assertTrue("the cover should be at least 160 of 780 wide", coverEnd >= 160f / 780 - 0.01f)
        listOf(R.string.player_pause, R.string.player_next, R.string.favourite, R.string.player_more).forEach { id ->
            node(id).reach().assertIsDisplayed().startsAtLeast(coverEnd)
        }
        // Where the room beside the cover is short (a bottom navigation bar), that part scrolls.
        composeRule.onNodeWithText("Night Bus Home").reach().assertIsDisplayed().startsAtLeast(coverEnd)
        composeRule.onNodeWithContentDescription("Next: Hollow").assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.player_position)).assertIsDisplayed()
        click(R.string.player_close)
        click(R.string.player_pause)
        click(R.string.player_next)
        click(R.string.player_shuffle)
        assertEquals(listOf("close", "play", "next", "shuffle"), pressed)
    }

    @Test
    fun rightToLeftTheCloseButtonIsAtTheRight() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.LayoutDirection(androidx.compose.ui.unit.LayoutDirection.Rtl)) {
                Content(EffectsPolicy())
            }
        }
        node(R.string.player_close).startsAtLeast(0.5f)
        // Previous stays at the reading start: the right edge.
        val previous = node(R.string.player_previous).fetchSemanticsNode().boundsInRoot
        val next = node(R.string.player_next).fetchSemanticsNode().boundsInRoot
        assertTrue("previous should sit right of next", previous.left > next.left)
    }

    private val sound = PlaybackSound(SleepTimer())

    private fun show(first: PlayerUiState = playing, effects: EffectsPolicy = EffectsPolicy()) {
        player = first
        composeRule.setContent { Content(effects) }
    }

    @Composable
    private fun Content(effects: EffectsPolicy) = OpenTuneTheme(darkTheme = true, effects = effects) {
        NowPlayingScreen(
            player = player,
            progress = { progress },
            light = null,
            output = output,
            actions = NowPlayingActions(
                onClose = { pressed += "close" },
                onTogglePlay = { pressed += "play" },
                onPrevious = { pressed += "previous" },
                onNext = { pressed += "next" },
                onShuffle = { pressed += "shuffle" },
                onRepeat = { pressed += "repeat" },
                onSeek = { pressed += "seek $it" },
                onOutput = { pressed += "output" },
                onSearchArtist = { pressed += "search $it" },
                onClearQueue = { pressed += "clear" },
                saving = saving.takeIf { withSaving },
                sound = sound,
            ),
            sheet = PlayerSheetState(open = true),
        )
    }

    private fun text(id: Int) = composeRule.activity.getString(id)

    private fun node(id: Int) = composeRule.onNodeWithContentDescription(text(id))

    private fun click(id: Int) {
        node(id).reach().performClick()
        composeRule.waitForIdle()
    }

    /** Its left edge lies at least [share] of the screen's width from the left. */
    private fun SemanticsNodeInteraction.startsAtLeast(share: Float): SemanticsNodeInteraction = apply {
        val left = fetchSemanticsNode().boundsInRoot.left
        val least = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.width * share
        assertTrue("left edge $left px, expected at least $least px", left >= least)
    }

    /** Scrolls to it when it lies in the scrolling part of the player. */
    private fun SemanticsNodeInteraction.reach(): SemanticsNodeInteraction = apply {
        runCatching { performScrollTo() }
    }

    private fun size(id: Int, dp: Int) {
        node(id).assertWidthIsEqualTo(dp.dp).assertHeightIsEqualTo(dp.dp)
    }

    private fun state(words: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, words)
}
