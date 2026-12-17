package com.opentune.app.ui.feature.library

import android.graphics.Bitmap
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.glass.SpecimenCovers
import com.opentune.app.ui.glass.SpecimenSong
import com.opentune.app.ui.isTab
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of the library in the real app, both themes, to the app's `files/captures/`.
 * Skipped unless run with `-e melofyCapture true` (optional `-e melofyCaptureTag <name>`).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LibraryCaptureTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var favourites: FavouritesRepository
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var history: PlayHistoryRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private var prefix = ""

    @Test
    fun captureTheLibrary() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        hilt.inject()
        val tag = InstrumentationRegistry.getArguments().getString("melofyCaptureTag")?.let { "$it-" } ?: ""
        val covers = SpecimenCovers(device.targetContext).songs
        val entries = covers.mapIndexed { index, song -> UiFixtures.entry("s$index", song.title, song.artist, song.cover) }
        val themes = listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)
        player.state.value = UiFixtures.nothingQueued()
        tab(R.string.destination_library)
        for (theme in themes) {
            use(theme, tag)
            shoot("00-empty")
        }
        fill(covers)
        for (theme in themes) {
            use(theme, tag)
            player.state.value = UiFixtures.paused(*entries.toTypedArray(), index = 1).copy(position = 98.seconds)
            library(covers[2].title)
            playerAndPicker(covers[1].title)
            homeAndSettings()
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    private fun library(song: String) {
        tab(R.string.destination_library)
        shoot("01-library")
        toTheEnd()
        shoot("02-library-end")
        scrollTo(text(R.string.library_favourites))
        press(text(R.string.library_favourites))
        shoot("03-favourites")
        composeRule.onNode(hasContentDescription(text(R.string.favourites_sort), substring = true)).performClick()
        shoot("04-sort")
        press(text(R.string.dialog_cancel))
        composeRule.onNodeWithContentDescription("More for $song").performClick()
        shoot("05-song-menu")
        Espresso.pressBack()
        Espresso.pressBack()
        settle()
        scrollTo("Late nights")
        press("Late nights")
        shoot("06-playlist")
        composeRule.onNodeWithContentDescription(text(R.string.playlist_options)).performClick()
        shoot("07-playlist-options")
        press(text(R.string.playlist_rename))
        shoot("08-rename")
        press(text(R.string.dialog_cancel))
        Espresso.pressBack()
        settle()
        scrollTo(text(R.string.library_recently_played))
        press(text(R.string.library_recently_played))
        shoot("09-recently-played")
        Espresso.pressBack()
        settle()
    }

    private fun playerAndPicker(title: String) {
        composeRule.onNode(hasContentDescription(title, substring = true) and hasContentDescription("More for $title").not() and hasClickAction()).performClick()
        shoot("10-player-star")
        composeRule.onNodeWithContentDescription(text(R.string.player_more)).performClick()
        shoot("11-player-menu")
        press(text(R.string.song_menu_add_to_playlist))
        shoot("12-picker")
        press(text(R.string.playlist_new))
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Rain")
        shoot("13-new-playlist")
        press(text(R.string.dialog_cancel))
        Espresso.pressBack()
        settle()
    }

    private fun homeAndSettings() {
        tab(R.string.destination_home)
        settle()
        toTheEnd()
        shoot("14-home-recent")
        composeRule.onNodeWithContentDescription(text(R.string.home_settings)).performScrollTo().performClick()
        settle()
        composeRule.onNode(hasText(text(R.string.settings_history)) and hasClickAction()).performScrollTo().performClick()
        settle()
        composeRule.onNodeWithText(text(R.string.history_clear)).performScrollTo()
        shoot("15-settings-history")
        Espresso.pressBack()
        Espresso.pressBack()
        settle()
    }

    private fun fill(songs: List<SpecimenSong>) = runBlocking {
        val details = songs.mapIndexed { index, song ->
            database.songIdentityDao().insert(SongIdentityEntity("s$index", "test", "ref$index"))
            SongDetails(SongId("s$index"), song.title, song.artist, artworkUrl = song.cover, duration = (200 + index * 17).seconds)
        }
        details.reversed().forEach { favourites.add(it) }
        playlists.add(make("One cover for the road, and a long name"), details[2])
        make("Nothing in it")
        val late = make("Late nights")
        details.forEach { playlists.add(late, it) }
        details.forEach { history.record(it) }
    }

    private suspend fun make(name: String): PlaylistId = (playlists.create(name) as AppResult.Success).value

    private fun use(theme: ThemeChoice, tag: String) {
        runBlocking { appearance.update { it.copy(theme = theme) } }
        prefix = "library-$tag${theme.name.lowercase()}"
    }

    private fun scrollTo(title: String) {
        composeRule.onNode(hasScrollToNodeAction() and hasAnyAncestor(hasScrollToNodeAction()).not()).performScrollToNode(hasText(title))
        settle()
        // Brought only just into view, it can still lie under the dock; below the screen, its visible bounds are empty.
        val height = composeRule.onRoot().fetchSemanticsNode().size.height
        repeat(TRIES) {
            val node = composeRule.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode()
            if (node.positionInRoot.y + node.size.height / 2 <= height * 0.6f) return
            composeRule.onRoot().performTouchInput { swipeUp(startY = height * 0.6f, endY = height * 0.3f, durationMillis = 600) }
            settle()
        }
    }

    private fun toTheEnd() {
        repeat(2) { composeRule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.1f) } }
        settle()
    }

    private fun press(title: String) {
        composeRule.onNode(hasText(title) and hasClickAction()).performClick()
        settle()
    }

    private fun tab(id: Int) = composeRule.onNode(isTab(text(id))).performClick()

    private fun settle() {
        composeRule.waitForIdle()
        Thread.sleep(SETTLE_MILLIS)
        composeRule.waitForIdle()
    }

    private fun shoot(name: String) {
        settle()
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(TRIES).firstNotNullOf { it }
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "$prefix-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)

    private companion object {
        const val SETTLE_MILLIS = 1_200L
        const val TRIES = 5
    }
}
