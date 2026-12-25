package com.opentune.app.ui.feature.library

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.LayoutDirection
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.FavouritesSort
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.PlaylistContents
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.cover
import com.opentune.app.testing.FakeSongSaving
import com.opentune.app.testing.InMemoryPlaylists
import com.opentune.app.testing.SearchFixtures.song
import com.opentune.app.ui.components.HANDLE_TAG_PREFIX
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Library and its pages, drawn from plain values: every state and everything that can be pressed. */
@RunWith(AndroidJUnit4::class)
class LibraryScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val saving = FakeSongSaving("a" to true, "b" to false, "c" to false)
    private val songs = listOf(song("a", "Amber", "Idris"), song("b", "Birch", "Mere"), song("c", "Cedar", null), song("d", "Dune", "Low Signal"))
    private val songActions = SongListActions({ done += "next ${it.id}" }, { done += "queue ${it.id}" }, saving)
    private val library = LibraryOverview(
        favourites = 4,
        favouriteCovers = songs.map { it.cover() },
        playlists = listOf(late().playlist, late("Morning").playlist),
        recent = songs.take(2),
    )

    @Test
    fun anEmptyLibrarySaysSoAndLeadsToSearchOrAPlaylist() {
        show { Library(Loaded.Ready(LibraryOverview())) }
        composeRule.onNode(hasText(text(R.string.destination_library)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.library_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.library_empty_detail)).assertIsDisplayed()
        click(R.string.queue_find_song)
        click(R.string.playlist_new)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("  Rain ")
        click(R.string.playlist_create)
        assertEquals(listOf("find", "create Rain"), done)
    }

    @Test
    fun everyPartOpensItsOwnPage() {
        show { Library(Loaded.Ready(library)) }
        link(text(R.string.library_favourites)).performClick()
        reach("Morning").performClick()
        reach(text(R.string.library_recently_played)).performClick()
        reach("Birch").performClick()
        assertEquals(listOf("favourites", "playlist Morning", "history", "now b"), done)
    }

    @Test
    fun downloadsAreTilesThatSayHowFarTheyHaveCome() {
        val downloads = DownloadsUi(
            done = listOf(songs[2]),
            coming = listOf(SongDownload(songs[3], DownloadState.WAITING)),
            progress = DownloadProgress(songs[3].id, 0.4f, 2, 5),
            lists = listOf(DownloadedList(DownloadOwner.Favourites, "Road", emptyList(), ListDownload(true, 3, 3))),
        )
        show { Library(Loaded.Ready(LibraryOverview(downloads = downloads))) }
        composeRule.onNode(hasText("Dune") and hasText("Downloading, 40%")).performClick()
        composeRule.onNode(hasText("Road") and hasText("3 songs")).assertIsDisplayed()
        composeRule.onNode(hasText("Cedar") and hasClickAction()).performClick()
        link(text(R.string.downloads_title)).performClick()
        assertEquals(listOf("downloads", "now c", "downloads"), done)
    }

    @Test
    fun partsWithNothingInThemAreNotShown() {
        show { Library(Loaded.Ready(LibraryOverview(playlists = listOf(late().playlist)))) }
        composeRule.onAllNodesWithText(text(R.string.library_favourites)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.library_recently_played)).assertCountEquals(0)
        composeRule.onAllNodesWithText(text(R.string.library_empty_title)).assertCountEquals(0)
        composeRule.onNodeWithText("Late").assertIsDisplayed()
    }

    @Test
    fun whileLoadingNothingIsClaimedAndAFailureOffersToTryAgain() {
        var ui by mutableStateOf<Loaded<LibraryOverview>>(Loaded.Loading)
        show { Library(ui) }
        composeRule.onAllNodesWithText(text(R.string.library_empty_title)).assertCountEquals(0)
        composeRule.onNodeWithContentDescription(text(R.string.library_loading)).assertExists()
        ui = Loaded.Failed
        composeRule.onNodeWithText(text(R.string.library_failed_title)).assertIsDisplayed()
        click(R.string.search_try_again)
        assertEquals(listOf("retry"), done)
    }

    @Test
    fun aSongsMenuPlaysNextQueuesAndKeeps() {
        show { Library(Loaded.Ready(library)) }
        fun choose(title: String, item: Int) {
            reach(title)
            composeRule.onNodeWithContentDescription("More for $title").performClick()
            click(item)
        }
        choose("Amber", R.string.song_menu_play_next)
        choose("Amber", R.string.song_menu_add_to_queue)
        choose("Amber", R.string.song_menu_remove_favourite)
        choose("Birch", R.string.song_menu_add_favourite)
        choose("Birch", R.string.song_menu_add_to_playlist)
        assertEquals(listOf("next a", "queue a"), done)
        assertEquals(listOf("unfavourite a", "favourite b", "choose b"), saving.done)
    }

    @Test
    fun favouritesPlayAllShuffleOrFromASong() {
        show { Favourites(Loaded.Ready(FavouritesUi(songs))) }
        composeRule.onNode(hasText(text(R.string.library_favourites)) and isHeading()).assertIsDisplayed()
        click(R.string.library_play)
        click(R.string.library_shuffle)
        composeRule.onNodeWithText("Cedar").performClick()
        composeRule.onNodeWithContentDescription(text(R.string.settings_back)).performClick()
        assertEquals(listOf("all abcd", "shuffle abcd", "from c in abcd", "back"), done)
    }

    @Test
    fun theOrderIsShownAndChosenFromFour() {
        show { Favourites(Loaded.Ready(FavouritesUi(songs, FavouritesSort.ARTIST))) }
        composeRule.onNodeWithContentDescription("Sort by, Artist").performClick()
        composeRule.onNode(hasText(text(R.string.sort_artist)) and androidx.compose.ui.test.isSelectable()).assertIsSelected()
        listOf(R.string.sort_recently_added, R.string.sort_title).forEach { composeRule.onNodeWithText(text(it)).assertIsDisplayed() }
        click(R.string.sort_most_played)
        assertEquals(listOf("sort MOST_PLAYED"), done)
    }

    @Test
    fun noFavouritesMeansNoButtonsThatDoNothing() {
        var ui by mutableStateOf<Loaded<FavouritesUi>>(Loaded.Ready(FavouritesUi()))
        show { Favourites(ui) }
        composeRule.onNodeWithText(text(R.string.favourites_empty_title)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.library_play)).assertCountEquals(0)
        ui = Loaded.Failed
        click(R.string.search_try_again)
        assertEquals(listOf("retry"), done)
    }

    @Test
    fun recentlyPlayedPlaysNowRemovesOneAndAsksBeforeClearing() {
        var ui by mutableStateOf<Loaded<List<Song>>>(Loaded.Ready(songs))
        show { RecentlyPlayed(ui) }
        composeRule.onNodeWithText("Birch").performClick()
        composeRule.onNodeWithContentDescription("More for Birch").performClick()
        click(R.string.history_remove_song)
        composeRule.onNodeWithContentDescription(text(R.string.history_clear)).performClick()
        composeRule.onNodeWithText("This forgets 4 songs", substring = true).assertIsDisplayed()
        click(R.string.search_cancel)
        assertEquals(listOf("now b", "remove b"), done)
        composeRule.onNodeWithContentDescription(text(R.string.history_clear)).performClick()
        click(R.string.search_clear_recent_confirm)
        assertEquals("clear", done.last())
        ui = Loaded.Ready(emptyList())
        composeRule.onNodeWithText(text(R.string.history_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.history_clear)).assertDoesNotExist()
    }

    @Test
    fun aPlaylistPlaysInItsOrder() {
        show { Playlist(Loaded.Ready(late())) }
        click(R.string.library_play)
        click(R.string.library_shuffle)
        composeRule.onNodeWithText("Birch").performClick()
        assertEquals(listOf("all abcd", "shuffle abcd", "from b in abcd"), done)
    }

    @Test
    fun songsAreMovedFromTheirActionsAndTheirMenuButNotPastTheEnds() {
        show { Playlist(Loaded.Ready(late())) }
        assertEquals(listOf("Move down", "Remove from playlist", "More for Amber"), actionsOf("Amber"))
        assertEquals(listOf("Move up", "Move down", "Remove from playlist", "More for Birch"), actionsOf("Birch"))
        assertEquals(listOf("Move up", "Remove from playlist", "More for Dune"), actionsOf("Dune"))
        act("Birch", "Move down")
        assertEquals("the list shows the move at once", listOf("Amber", "Cedar", "Birch", "Dune"), shownOrder())
        composeRule.onNodeWithContentDescription("More for Dune").performClick()
        click(R.string.queue_move_up)
        act("Amber", "Remove from playlist")
        assertEquals(listOf("move b after c", "move d after c", "remove a"), done)
    }

    @Test
    fun draggingTheHandleMovesASongAndAMoveThatDoesNotLastGoesBack() {
        show { Playlist(Loaded.Ready(late())) }
        composeRule.onNodeWithTag(HANDLE_TAG_PREFIX + "a", useUnmergedTree = true).performTouchInput {
            down(center)
            repeat(60) { moveBy(Offset(0f, 8f)) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue("moves: $done", done.single().startsWith("move a after "))
        // Nothing saved it (this screen's playlist stays as it was), so the saved order returns.
        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.waitForIdle()
        assertEquals(listOf("Amber", "Birch", "Cedar", "Dune"), shownOrder())
    }

    @Test
    fun aPlaylistIsRenamedWithAValidNameOnly() {
        show { Playlist(Loaded.Ready(late())) }
        composeRule.onNodeWithContentDescription(text(R.string.playlist_options)).performClick()
        click(R.string.playlist_rename)
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextReplacement("   ")
        composeRule.onNodeWithText(text(R.string.playlist_save)).assertIsNotEnabled()
        field.performTextReplacement(" Later ")
        composeRule.onNodeWithText(text(R.string.playlist_save)).assertIsEnabled().performClick()
        assertEquals(listOf("rename Late to Later"), done)
    }

    @Test
    fun deletingAPlaylistAsksFirst() {
        show { Playlist(Loaded.Ready(late())) }
        listOf(R.string.dialog_cancel, R.string.playlist_delete_confirm).forEach { answer ->
            composeRule.onNodeWithContentDescription(text(R.string.playlist_options)).performClick()
            click(R.string.playlist_delete)
            composeRule.onNodeWithText("Delete Late?").assertIsDisplayed()
            click(answer)
        }
        assertEquals(listOf("delete Late"), done)
    }

    @Test
    fun anEmptyPlaylistLeadsToSearchAndAGoneOneSaysSo() {
        var ui by mutableStateOf<Loaded<PlaylistContents?>>(Loaded.Ready(InMemoryPlaylists.contents(PlaylistId("Late"), "Late", emptyList())))
        show { Playlist(ui) }
        composeRule.onNodeWithText(text(R.string.playlist_empty_title)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.library_play)).assertCountEquals(0)
        click(R.string.queue_find_song)
        assertEquals(listOf("find"), done)
        ui = Loaded.Ready(null)
        composeRule.onNodeWithText(text(R.string.playlist_gone_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(text(R.string.playlist_options)).assertDoesNotExist()
        ui = Loaded.Failed
        click(R.string.search_try_again)
        assertEquals("retry", done.last())
    }

    @Test
    fun thePickerOffersANewPlaylistFirstThenEveryPlaylist() {
        show { PlaylistPicker(Loaded.Ready(library.playlists), { done += "into ${it.name}" }, { done += "new $it" }, { done += "closed" }) }
        composeRule.onNodeWithText("Morning").performClick()
        click(R.string.playlist_new)
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Rain")
        click(R.string.playlist_create)
        assertEquals(listOf("closed", "into Morning", "closed", "new Rain"), done)
    }

    @Test
    fun withVeryLargeTextAndLessMotionEverythingCanStillBeReached() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                OpenTuneTheme(darkTheme = false, effects = EffectsPolicy(lessMotion = true, solidPanels = true)) { Library(Loaded.Ready(library)) }
            }
        }
        reach(text(R.string.playlist_new)).assertIsDisplayed()
        reach("Birch").assertIsDisplayed().performClick()
        assertEquals(listOf("now b"), done)
    }

    @Test
    fun aPlaylistWithVeryLargeTextKeepsItsButtonsAndHandles() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                OpenTuneTheme { Playlist(Loaded.Ready(late("A long playlist name for a small phone"))) }
            }
        }
        reach(text(R.string.library_shuffle)).assertIsDisplayed()
        reach("Dune").assertIsDisplayed()
        composeRule.onNodeWithTag(HANDLE_TAG_PREFIX + "d", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("More for Dune").assertIsDisplayed()
    }

    @Test
    fun onItsSideAndRightToLeftTheLibraryCanBeReached() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(780.dp, 360.dp))) {
                DeviceConfigurationOverride(DeviceConfigurationOverride.LayoutDirection(androidx.compose.ui.unit.LayoutDirection.Rtl)) {
                    OpenTuneTheme { Library(Loaded.Ready(library)) }
                }
            }
        }
        val title = composeRule.onNode(hasText(text(R.string.destination_library)) and isHeading()).fetchSemanticsNode().boundsInRoot
        assertTrue("the title starts at the right", title.center.x > composeRule.onRoot().fetchSemanticsNode().boundsInRoot.center.x)
        reach("Morning").assertIsDisplayed()
        reach("Birch").assertIsDisplayed()
    }

    @Composable
    private fun Library(ui: Loaded<LibraryOverview>) = LibraryContent(
        ui,
        LibraryScreenActions(
            onImportPlaylist = {},
            onFavourites = { done += "favourites" },
            onPlaylist = { done += "playlist $it" },
            onRecentlyPlayed = { done += "history" },
            onDownloads = { done += "downloads" },
            onFindSong = { done += "find" },
            onCreatePlaylist = { done += "create $it" },
            onPlayNow = { done += "now ${it.id}" },
            songs = songActions,
        ),
        onRetry = { done += "retry" },
        PaddingValues(),
    )

    @Composable
    private fun Favourites(ui: Loaded<FavouritesUi>) = FavouritesContent(
        ui,
        FavouritesActions(
            onBack = { done += "back" },
            onPlayAll = { done += "all ${it.ids()}" },
            onShuffle = { done += "shuffle ${it.ids()}" },
            onPlayFrom = { all, song -> done += "from ${song.id} in ${all.ids()}" },
            songs = songActions,
        ),
        onSort = { done += "sort $it" },
        onRetry = { done += "retry" },
        PaddingValues(),
    )

    @Composable
    private fun RecentlyPlayed(ui: Loaded<List<Song>>) = RecentlyPlayedContent(
        ui,
        RecentlyPlayedActions({ done += "back" }, { done += "now ${it.id}" }, { done += "remove ${it.id}" }, { done += "clear" }, songActions),
        onRetry = { done += "retry" },
        PaddingValues(),
    )

    @Composable
    private fun Playlist(ui: Loaded<PlaylistContents?>) = PlaylistContent(
        ui,
        PlaylistActions(
            onBack = { done += "back" },
            onPlayAll = { _, all -> done += "all ${all.ids()}" },
            onShuffle = { _, all -> done += "shuffle ${all.ids()}" },
            onPlayFrom = { _, all, song -> done += "from ${song.id} in ${all.ids()}" },
            onRename = { playlist, name -> done += "rename ${playlist.name} to $name" },
            onDelete = { done += "delete ${it.name}" },
            onRemove = { _, song -> done += "remove ${song.id}" },
            onMove = { _, song, after -> done += "move ${song.id} after $after" },
            onFindSong = { done += "find" },
            songs = songActions,
        ),
        onRetry = { done += "retry" },
        PaddingValues(),
    )

    private fun show(content: @Composable () -> Unit) = composeRule.setContent { OpenTuneTheme(darkTheme = true) { content() } }

    private fun late(name: String = "Late") = InMemoryPlaylists.contents(PlaylistId(name), name, songs)

    private fun List<Song>.ids() = joinToString("") { it.id.value }

    private fun text(id: Int) = composeRule.activity.getString(id)

    private fun click(id: Int) {
        link(text(id)).performClick()
        composeRule.waitForIdle()
    }

    private fun link(title: String) = composeRule.onNode(hasText(title) and hasClickAction())

    /** Scrolls the page (not the row of playlists in it) until [title] is there. */
    private fun reach(title: String): SemanticsNodeInteraction {
        composeRule.onNode(hasScrollToNodeAction() and hasAnyAncestor(hasScrollToNodeAction()).not()).performScrollToNode(hasText(title))
        return link(title)
    }

    private fun actionsOf(title: String) = reach(title).fetchSemanticsNode().config[SemanticsActions.CustomActions].map { it.label }

    private fun act(title: String, label: String) {
        val action = reach(title).fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }
        composeRule.runOnUiThread { action.action() }
        composeRule.waitForIdle()
    }

    private fun shownOrder() = listOf("Amber", "Birch", "Cedar", "Dune").sortedBy { link(it).fetchSemanticsNode().boundsInRoot.top }
}
