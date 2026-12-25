package com.opentune.app.ui.feature.library

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.FavouritesRepository
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isTab
import com.opentune.app.ui.openSettings
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The library in the real app: the real view models, repositories and Room, and a player that plays nothing. */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LibraryInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var favourites: FavouritesRepository
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var history: PlayHistoryRepository
    @Inject lateinit var setting: HistorySettingRepository

    @Before
    fun setUp() {
        hilt.inject()
        listOf("bus", "hollow", "amber", "birch").forEach { id ->
            runBlocking { database.songIdentityDao().insert(SongIdentityEntity(id, "test", "ref-$id")) }
        }
    }

    @Test
    fun aStarInThePlayerBecomesAFavouriteInTheLibrary() {
        player.state.value = UiFixtures.paused(nightBus, hollow)
        openPlayer()
        val star = hasContentDescription(string(R.string.favourite))
        composeRule.waitUntilExactlyOneExists(star and state(R.string.player_mode_off), TIMEOUT)
        composeRule.onNode(star).performClick()
        composeRule.onNode(star and state(R.string.player_mode_on)).assertIsDisplayed()
        composeRule.waitUntil(TIMEOUT) { favouriteIds() == listOf("bus") }
        // The next song has a star of its own.
        player.state.value = UiFixtures.paused(nightBus, hollow, index = 1)
        composeRule.waitUntilExactlyOneExists(star and state(R.string.player_mode_off), TIMEOUT)
        Espresso.pressBack()
        tab(R.string.destination_library)
        openLink(string(R.string.library_favourites))
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.library_favourites)), TIMEOUT)
        // The page keeps the dock, with Library chosen; pressing Library goes back to it.
        composeRule.onNode(isTab(string(R.string.destination_library))).assertIsSelected()
        tab(R.string.destination_library)
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_library)), TIMEOUT)
    }

    @Test
    fun removingAFavouriteFromItsListCanBeUndone() {
        val added = save("amber", "Amber")
        player.state.value = UiFixtures.nothingQueued()
        openFavourites()
        menu("Amber", R.string.song_menu_remove_favourite)
        awaitText(string(R.string.favourites_empty_title))
        awaitText(string(R.string.message_favourite_removed, "Amber"))
        composeRule.onNodeWithText(string(R.string.message_undo)).performClick()
        awaitText("Amber")
        assertEquals(added, runBlocking { (favourites.favourites().first() as AppResult.Success).value.single().addedAt })
    }

    @Test
    fun aListPlaysFromTheSongPressedAndTheOrderIsRemembered() {
        save("amber", "Amber")
        save("birch", "Birch")
        player.state.value = UiFixtures.nothingQueued()
        openFavourites()
        composeRule.onNodeWithText("Amber").performClick()
        composeRule.waitUntil(TIMEOUT) { player.commands == listOf("play [birch, amber] from 1") }
        composeRule.onNodeWithContentDescription("Sort by, Recently added").performClick()
        composeRule.onNodeWithText(string(R.string.sort_title)).performClick()
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Sort by, Title"), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.library_play)).performClick()
        composeRule.waitUntil(TIMEOUT) { "play [amber, birch] from 0" in player.commands && "setShuffle false" in player.commands }
        Espresso.pressBack()
        openLink(string(R.string.library_favourites))
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Sort by, Title"), TIMEOUT)
    }

    @Test
    fun aPlaylistIsMadeFromThePlayerFilledRenamedAndDeleted() {
        player.state.value = UiFixtures.paused(nightBus, hollow)
        openPlayer()
        addToPlaylist()
        composeRule.onNodeWithText(string(R.string.playlist_new)).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Late")
        composeRule.onNodeWithText(string(R.string.playlist_create)).performClick()
        awaitText(string(R.string.message_added_to_playlist, nightBus.title.orEmpty(), "Late"))
        // Again, into the same one.
        addToPlaylist()
        openLink("Late")
        awaitText(string(R.string.message_already_in_playlist, nightBus.title.orEmpty(), "Late"))
        Espresso.pressBack()

        tab(R.string.destination_library)
        openLink("Late")
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.playlist_pane)), TIMEOUT)
        options(R.string.playlist_rename)
        // Typing starts at once: the field has the focus although the menu was closing as it opened.
        composeRule.waitUntilExactlyOneExists(hasSetTextAction() and isFocused(), TIMEOUT)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Later")
        composeRule.onNodeWithText(string(R.string.playlist_save)).performClick()
        awaitText("Later")
        options(R.string.playlist_delete)
        composeRule.onNodeWithText(string(R.string.playlist_delete_confirm)).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_library)), TIMEOUT)
        awaitText(string(R.string.library_empty_title))
    }

    @Test
    fun aMoveInAPlaylistIsSavedAndASongTakenOutComesBack() {
        val id = runBlocking {
            val id = (playlists.create("Late") as AppResult.Success).value
            listOf("bus", "hollow", "amber").forEach { playlists.add(id, details(it, it.replaceFirstChar(Char::uppercase))) }
            id
        }
        player.state.value = UiFixtures.nothingQueued()
        tab(R.string.destination_library)
        openLink("Late")
        menu("Amber", R.string.queue_move_up)
        composeRule.waitUntil(TIMEOUT) { order(id) == listOf("bus", "amber", "hollow") }
        menu("Amber", R.string.playlist_remove_song)
        composeRule.waitUntil(TIMEOUT) { order(id) == listOf("bus", "hollow") }
        awaitText(string(R.string.message_undo))
        composeRule.onNodeWithText(string(R.string.message_undo)).performClick()
        composeRule.waitUntil(TIMEOUT) { order(id) == listOf("bus", "amber", "hollow") }
    }

    @Test
    fun homeShowsWhatWasPlayedAndPlaysItAgain() {
        player.state.value = UiFixtures.nothingQueued()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.home_empty_title)), TIMEOUT)
        composeRule.onNodeWithText(string(R.string.library_recently_played)).assertDoesNotExist()
        runBlocking { history.record(details("amber", "Amber")) }
        awaitText("Amber")
        composeRule.onNode(hasText("Amber") and hasClickAction()).performScrollTo().performClick()
        composeRule.waitUntil(TIMEOUT) { player.commands == listOf("playNow amber") }
    }

    @Test
    fun settingsStopsRememberingAndClearsWhatWasPlayed() {
        runBlocking { history.record(details("amber", "Amber")) }
        player.state.value = UiFixtures.nothingQueued()
        composeRule.openSettings(::string)
        openPart(R.string.settings_history)
        val remember = hasText(string(R.string.settings_remember_plays)) and hasClickAction()
        composeRule.waitUntilExactlyOneExists(remember, TIMEOUT)
        composeRule.onNode(remember).performScrollTo().performClick()
        composeRule.waitUntil(TIMEOUT) { !runBlocking { setting.rememberPlays.first() } }
        awaitText(string(R.string.settings_remember_plays_off))
        composeRule.onNodeWithText(string(R.string.history_clear)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.search_clear_recent_confirm)).performClick()
        awaitText(string(R.string.settings_no_plays))
        assertEquals(0, runBlocking { (history.recentlyPlayed().first() as AppResult.Success).value.size })
    }

    /** From Settings' first page; its parts appear once everything has been read from disk. */
    private fun openPart(title: Int) {
        composeRule.waitUntilExactlyOneExists(hasText(string(title)) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(string(title)) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilExactlyOneExists(isScreen(string(title)), TIMEOUT)
    }

    private fun openPlayer() {
        val song = hasContentDescription(nightBus.title.orEmpty(), substring = true) and hasClickAction()
        composeRule.waitUntilExactlyOneExists(song, TIMEOUT)
        composeRule.onNode(song).performClick()
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.player_pane)), TIMEOUT)
    }

    private fun addToPlaylist() {
        composeRule.onNodeWithContentDescription(string(R.string.player_more)).performClick()
        composeRule.onNodeWithText(string(R.string.song_menu_add_to_playlist)).performClick()
        composeRule.waitForIdle()
    }

    private fun openFavourites() {
        tab(R.string.destination_library)
        openLink(string(R.string.library_favourites))
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.library_play)), TIMEOUT)
    }

    private fun openLink(title: String) {
        composeRule.waitUntilExactlyOneExists(hasText(title) and hasClickAction(), TIMEOUT)
        composeRule.onNode(hasText(title) and hasClickAction()).performClick()
    }

    private fun options(@StringRes item: Int) {
        composeRule.onNodeWithContentDescription(string(R.string.playlist_options)).performClick()
        composeRule.onNodeWithText(string(item)).performClick()
        composeRule.waitForIdle()
    }

    private fun menu(title: String, @StringRes item: Int) {
        composeRule.waitUntilExactlyOneExists(hasContentDescription("More for $title"), TIMEOUT)
        composeRule.onNodeWithContentDescription("More for $title").performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(item)), TIMEOUT)
        composeRule.onNodeWithText(string(item)).performClick()
    }

    private fun save(id: String, title: String) = runBlocking {
        Thread.sleep(5) // so each has a time of its own
        favourites.add(details(id, title))
        (favourites.favourites().first() as AppResult.Success).value.first().addedAt
    }

    private fun details(id: String, title: String) = SongDetails(SongId(id), title, "Artist")

    private fun favouriteIds() = runBlocking { (favourites.favourites().first() as AppResult.Success).value.map { it.song.id.value } }

    private fun order(id: PlaylistId) = runBlocking { (playlists.playlist(id).first() as AppResult.Success).value!!.songs.map { it.id.value } }

    private fun tab(@StringRes id: Int) = composeRule.onNode(isTab(string(id))).performClick()

    private fun awaitText(text: String) = composeRule.waitUntilAtLeastOneExists(hasText(text), TIMEOUT)

    private fun state(@StringRes id: Int) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(id))

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private companion object {
        const val TIMEOUT = 5_000L
    }
}
