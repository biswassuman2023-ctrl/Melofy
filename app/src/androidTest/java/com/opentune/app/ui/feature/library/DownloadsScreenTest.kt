package com.opentune.app.ui.feature.library

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.DownloadMark
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.DownloadProblem
import com.opentune.app.domain.model.DownloadProgress
import com.opentune.app.domain.model.DownloadState
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongDownload
import com.opentune.app.domain.model.SongId
import com.opentune.app.testing.FakeSongSaving
import com.opentune.app.testing.SearchFixtures.glasshouse
import com.opentune.app.testing.SearchFixtures.hollow
import com.opentune.app.testing.SearchFixtures.nightBus
import com.opentune.app.ui.components.SongSaving
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadsScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private val marks = MutableStateFlow(emptyMap<SongId, DownloadMark>())
    private val list = MutableStateFlow(ListDownload())
    private val saving = object : SongSaving by FakeSongSaving() {
        override fun download(songId: SongId) = marks.map { it[songId] ?: DownloadMark.IMPOSSIBLE }
        override fun keepDownload(song: SongDetails) {
            done += "keep ${song.id}"
        }
        override fun removeDownload(song: SongDetails) {
            done += "remove ${song.id}"
        }
        override fun listDownload(owner: DownloadOwner) = list
        override fun keepList(owner: DownloadOwner) {
            done += "keep $owner"
        }
        override fun releaseList(owner: DownloadOwner) {
            done += "release $owner"
        }
    }
    private val actions = FavouritesActions(
        onBack = { done += "back" },
        onPlayAll = { done += "all ${it.size}" },
        onShuffle = { done += "shuffle ${it.size}" },
        onPlayFrom = { all, song -> done += "from ${song.id} of ${all.size}" },
        songs = SongListActions({}, {}, saving),
    )

    @Test
    fun songsOnThePhonePlayAndTheOthersSayWhereTheyAre() {
        val coming = listOf(
            SongDownload(nightBus, DownloadState.WAITING),
            SongDownload(hollow, DownloadState.FAILED, DownloadProblem.NO_SPACE),
        )
        var ui by mutableStateOf(DownloadsUi(listOf(glasshouse), coming, DownloadProgress(nightBus.id, 0.4f, 2_000_000, 5_000_000)))
        composeRule.setContent { OpenTuneTheme { DownloadsContent(Loaded.Ready(ui), actions, {}, PaddingValues()) } }
        composeRule.onNodeWithText("2.0 of 5.0 MB").assertIsDisplayed()
        composeRule.onNodeWithText("40%").assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.download_no_space)).assertIsDisplayed()
        ui = ui.copy(progress = null)
        composeRule.onNodeWithText(text(R.string.download_waiting)).assertIsDisplayed()
        ui = ui.copy(waitsForWifi = true)
        composeRule.onNodeWithText(text(R.string.download_waiting_wifi)).assertIsDisplayed()
        composeRule.onNode(hasText(glasshouse.title) and hasClickAction()).performClick()
        composeRule.onNodeWithText(text(R.string.library_play)).performClick()
        assertEquals(listOf("from ${glasshouse.id} of 1", "all 1"), done)
        ui = DownloadsUi()
        composeRule.onNodeWithText(text(R.string.downloads_empty_title)).assertIsDisplayed()
    }

    @Test
    fun aSongsMenuOffersOnlyWhatCanBeDone() {
        composeRule.setContent { OpenTuneTheme { Favourites(listOf(hollow)) } }
        fun menu() = composeRule.onNodeWithContentDescription("More for ${hollow.title}").performClick()
        menu()
        composeRule.onAllNodesWithText(text(R.string.song_menu_download)).assertCountEquals(0)
        mapOf(
            DownloadMark.POSSIBLE to R.string.song_menu_download,
            DownloadMark.WAITING to R.string.song_menu_cancel_download,
            DownloadMark.DONE to R.string.song_menu_remove_download,
            DownloadMark.FAILED to R.string.song_menu_download_again,
        ).entries.forEachIndexed { index, (mark, words) ->
            marks.value = mapOf(hollow.id to mark)
            if (index > 0) menu()
            composeRule.waitForIdle()
            composeRule.onNodeWithText(text(words)).performClick()
        }
        assertEquals(listOf("keep", "remove", "remove", "keep").map { "$it ${hollow.id}" }, done)
    }

    @Test
    fun aWholeListIsKeptAndLetGoOnlyWhenAsked() {
        composeRule.setContent { OpenTuneTheme { Favourites(listOf(hollow, nightBus)) } }
        composeRule.onAllNodesWithText(text(R.string.list_download)).assertCountEquals(0)
        list.value = ListDownload(possible = 2)
        composeRule.onNodeWithText(text(R.string.list_download)).performClick()
        list.value = ListDownload(kept = true, possible = 2, done = 1)
        composeRule.onNodeWithText("Downloaded 1 of 2").assertIsDisplayed()
        list.value = ListDownload(kept = true, possible = 2, done = 2)
        composeRule.onNodeWithText(text(R.string.list_downloaded)).performClick()
        composeRule.onNodeWithText(text(R.string.list_remove_question)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.downloads_remove_confirm)).performClick()
        assertEquals(listOf("keep Favourites", "release Favourites"), done)
    }

    @androidx.compose.runtime.Composable
    private fun Favourites(songs: List<Song>) = FavouritesContent(Loaded.Ready(FavouritesUi(songs)), actions, {}, {}, PaddingValues())

    private fun text(id: Int) = composeRule.activity.getString(id)
}
