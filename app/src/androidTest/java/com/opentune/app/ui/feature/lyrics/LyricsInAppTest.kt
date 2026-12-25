package com.opentune.app.ui.feature.lyrics

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.view.WindowCompat
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.LyricsCredit
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.playback.controller.QueueEntry
import com.opentune.app.provider.api.LyricsAnswer
import com.opentune.app.provider.api.LyricsDocument
import com.opentune.app.provider.api.LyricsFormat
import com.opentune.app.provider.api.LyricsProvider
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.ScriptedLyricsProvider
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import com.opentune.app.ui.checkScreenAccessibility
import com.opentune.app.ui.enableScreenAccessibilityChecks
import com.opentune.app.ui.glass.SpecimenCovers
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isTab
import com.opentune.app.ui.openSettings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Lyrics in the real app: the real view model, repository, registry, Room and settings, over one
 * scripted source that never touches the network and a player that plays nothing. The pictures
 * ([captureLyrics]) are taken only with `-e melofyCapture true` (optional `-e melofyCaptureTag`).
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LyricsInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var source: ScriptedLyricsProvider
    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository

    private val device = InstrumentationRegistry.getInstrumentation()

    @Before
    fun setUp() {
        hilt.inject()
        source.answer = AppResult.Success(words)
        player.state.value = UiFixtures.paused(nightBus, hollow)
    }

    @Test
    fun onlyOpeningThePlayerAsksForAndShowsTheWords() {
        composeRule.waitForIdle()
        Thread.sleep(1_000)
        assertEquals("nothing is sent while the player is shut", 0, source.asked.size)

        openPlayer()
        awaitLine("The city is asleep")
        assertEquals("Night Bus Home", source.asked.single().first.title)

        // The same song again comes from the phone.
        Espresso.pressBack()
        openPlayer()
        awaitLine("The city is asleep")
        assertEquals(1, source.asked.size)
    }

    @Test
    fun aLineJumpsAndBackGoesLyricsThenPlayer() {
        openPlayer()
        awaitLine("The city is asleep").performClick()
        composeRule.onNodeWithText("but the rails are awake").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("seekTo ${65.seconds}"), player.commands)
        Espresso.pressBack()
        composeRule.onNode(isScreen(string(R.string.lyrics_pane))).assertDoesNotExist()
        composeRule.onNode(isScreen(string(R.string.player_pane))).assertExists()
        Espresso.pressBack()
        composeRule.onNode(isScreen(string(R.string.player_pane))).assertDoesNotExist()
    }

    @Test
    fun timingIsRememberedForTheSong() {
        openPlayer()
        awaitLine("The city is asleep").performClick()
        composeRule.onNodeWithContentDescription(string(R.string.lyrics_timing)).performClick()
        composeRule.onNodeWithText(string(R.string.lyrics_later)).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.lyrics_timing_later, "0.1")), TIMEOUT)
        player.state.value = UiFixtures.paused(nightBus, hollow, index = 1)
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.lyrics_timing_as_given)), TIMEOUT)
        player.state.value = UiFixtures.paused(nightBus, hollow)
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.lyrics_timing_later, "0.1")), TIMEOUT)
    }

    @Test
    fun outOfReachCanBeTriedAgain() {
        source.answer = AppResult.Failure(AppError.Network)
        openPlayer()
        openFromMore()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.lyrics_unreachable)), TIMEOUT)
        source.answer = AppResult.Success(words)
        composeRule.onNodeWithText(string(R.string.search_try_again)).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("The city is asleep"), TIMEOUT)
    }

    @Test
    fun switchedOffNothingIsAskedAndThereIsNoWayIn() {
        openSettings()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.settings_show_lyrics)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.settings_show_lyrics)).performScrollTo().performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.settings_show_lyrics_off)), TIMEOUT)
        Espresso.pressBack()
        Espresso.pressBack()
        openPlayer()
        Thread.sleep(1_000)
        composeRule.onNodeWithContentDescription(string(R.string.player_more)).performClick()
        composeRule.onNodeWithText(string(R.string.lyrics_pane)).assertDoesNotExist()
        assertEquals(0, source.asked.size)
    }

    /** The player's icons lie on the cover and are white; the lyrics' lie on its pale light. */
    @Test
    fun inTheLightThemeTheStatusBarIconsCanBeReadOverTheLyrics() {
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.LIGHT) } }
        openPlayer()
        composeRule.waitUntil(TIMEOUT) { !darkIcons() }
        awaitLine("The city is asleep").performClick()
        composeRule.waitUntil(TIMEOUT) { darkIcons() }
        Espresso.pressBack()
        composeRule.waitUntil(TIMEOUT) { !darkIcons() }
    }

    private fun darkIcons(): Boolean {
        var dark = false
        device.runOnMainSync {
            val window = composeRule.activity.window
            dark = WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
        }
        return dark
    }

    @Test
    fun theLyricsPassTheChecksInTheDarkTheme() = check(ThemeChoice.DARK)

    @Test
    fun theLyricsPassTheChecksInTheLightTheme() = check(ThemeChoice.LIGHT)

    /** Google's accessibility checks over the player with its line, the lyrics and their settings. */
    private fun check(theme: ThemeChoice) {
        runBlocking { appearance.update { it.copy(theme = theme) } }
        openPlayer()
        awaitLine("The city is asleep")
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        awaitLine("The city is asleep").performClick()
        composeRule.onNodeWithContentDescription(string(R.string.lyrics_timing)).performClick()
        composeRule.checkScreenAccessibility()
        Espresso.pressBack()
        Espresso.pressBack()
        openSettings()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.settings_clear_lyrics)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.settings_clear_lyrics)).performScrollTo()
        composeRule.checkScreenAccessibility()
    }

    @Test
    fun captureLyrics() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("melofyCapture") == "true")
        val songs = SpecimenCovers(device.targetContext).songs
            .mapIndexed { index, song -> UiFixtures.entry("s$index", song.title, song.artist, song.cover) }
        val tag = arguments.getString("melofyCaptureTag")?.let { "$it-" } ?: ""
        for (theme in listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)) {
            runBlocking { appearance.update { it.copy(theme = theme) } }
            states(songs, "lyrics-$tag${theme.name.lowercase()}")
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    private fun states(songs: List<QueueEntry>, prefix: String) {
        val all = songs.toTypedArray()
        fun play(index: Int, at: Int = 63) {
            player.state.value = UiFixtures.playing(*all, index = index).copy(position = at.seconds)
            settle()
        }
        source.answer = AppResult.Success(words)
        play(0)
        openPlayer(songs[0])
        settle(); shoot("$prefix-00-player-line")
        openFromMore()
        settle(); shoot("$prefix-01-words")
        composeRule.onNodeWithContentDescription(string(R.string.lyrics_timing)).performClick()
        settle(); shoot("$prefix-02-timing")
        composeRule.onNodeWithContentDescription(string(R.string.lyrics_timing)).performClick()
        play(1, at = 73); shoot("$prefix-03-another-cover")
        player.state.value = player.state.value.copy(isPlaying = false, playWhenReady = false)
        composeRule.onNodeWithTag(LYRICS_LIST).performTouchInput { swipeUp() }
        settle(); shoot("$prefix-04-scrolled")
        source.answer = AppResult.Success(LyricsAnswer.Words(listOf(LyricsDocument(LyricsFormat.PLAIN, PLAIN)), CREDIT))
        play(2); shoot("$prefix-05-plain")
        source.answer = AppResult.Failure(AppError.NotFound)
        play(3); shoot("$prefix-06-none")
        source.answer = AppResult.Failure(AppError.Network)
        play(4); shoot("$prefix-07-unreachable")
        Espresso.pressBack()
        Espresso.pressBack()
        openSettings()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.settings_clear_lyrics)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.settings_clear_lyrics)).performScrollTo()
        settle(); shoot("$prefix-08-settings")
        Espresso.pressBack()
        Espresso.pressBack()
        settle()
    }

    private fun openSettings() {
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_home)), TIMEOUT)
        composeRule.openSettings(::string)
        openPart(R.string.lyrics_pane)
    }

    /** From Settings' first page; its parts appear once everything has been read from disk. */
    private fun openPart(title: Int) {
        composeRule.waitUntilExactlyOneExists(hasText(string(title)) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(string(title)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilExactlyOneExists(isScreen(string(title)), TIMEOUT)
    }

    private fun openPlayer(song: QueueEntry = nightBus) {
        composeRule.onNode(isTab(string(R.string.destination_home))).performClick()
        composeRule.onNode(hasContentDescription("${song.title}, ${song.artistLine}", substring = true) and hasClickAction()).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.player_pane)), TIMEOUT)
    }

    private fun openFromMore() {
        composeRule.onNodeWithContentDescription(string(R.string.player_more)).performClick()
        composeRule.onNodeWithText(string(R.string.lyrics_pane)).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.lyrics_pane)), TIMEOUT)
    }

    private fun awaitLine(words: String) = hasContentDescription("${string(R.string.lyrics_pane)}, $words").let {
        composeRule.waitUntilExactlyOneExists(it, TIMEOUT)
        composeRule.onNode(it)
    }

    private fun settle() {
        composeRule.waitForIdle()
        composeRule.waitUntilDoesNotExist(hasText(string(R.string.lyrics_finding)), TIMEOUT)
        Thread.sleep(SETTLE_MILLIS)
        composeRule.waitForIdle()
    }

    private fun shoot(name: String) {
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(5).firstNotNullOf { it }
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    @Module
    @InstallIn(SingletonComponent::class)
    object ScriptedLyricsModule {
        @Provides
        @Singleton
        fun source() = ScriptedLyricsProvider()

        @Provides
        @IntoSet
        fun lyrics(source: ScriptedLyricsProvider): LyricsProvider = source
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val SETTLE_MILLIS = 2_500L
        val CREDIT = LyricsCredit("https://example.com/song", "Ada")

        /** Made-up words, timed by the word, in LRC's extended form. */
        val LRC = """
            [00:50.00]<00:50.00>Last <00:50.60>call <00:51.20>at <00:51.50>the <00:51.80>corner
            [00:55.00]<00:55.00>a <00:55.30>coin <00:55.90>and <00:56.30>a <00:56.60>window <00:57.40>seat
            [01:00.00]<01:00.00>The <01:00.40>city <01:01.40>is <01:02.00>asleep
            [01:05.00]<01:05.00>but <01:05.40>the <01:05.70>rails <01:06.50>are <01:06.90>awake
            [01:10.00]<01:10.00>Leave <01:10.50>the <01:10.80>lamp <01:11.40>in <01:11.70>the <01:12.00>hallway, <01:13.00>I <01:13.30>am <01:13.60>nearly <01:14.20>there
            [01:15.00]<01:15.00>nearly <01:15.80>there
            [01:30.00]<01:30.00>Rain <01:30.70>on <01:31.00>the <01:31.30>junction
            [01:35.00]<01:35.00>names <01:35.60>I <01:35.90>almost <01:36.60>know
        """.trimIndent()
        val PLAIN = "Last call at the corner\na coin and a window seat\n\nThe city is asleep\nbut the rails are awake\n\nLeave the lamp in the hallway,\nI am nearly there"
        val words = LyricsAnswer.Words(listOf(LyricsDocument(LyricsFormat.LRC, LRC)), CREDIT)
    }
}
