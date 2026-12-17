package com.opentune.app.ui.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.ImportState
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.model.ImportWork
import com.opentune.app.domain.model.ImportedSong
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaylistImport
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MusicServerScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var ui by mutableStateOf(MusicServerUiState(known = true))
    private val done = mutableListOf<String>()

    @Test
    fun signingInSendsWhatWasTypedAndSaysWhatWentWrong() {
        show()
        field(R.string.server_address).performTextInput("music.test")
        field(R.string.server_username).performTextInput("sam")
        field(R.string.server_password).apply {
            performTextInput("sesame")
            assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
            performImeAction()
        }
        assertEquals(listOf("connect music.test sam sesame"), done)
        ui = ui.copy(connecting = true)
        composeRule.onNodeWithText(text(R.string.server_connecting)).performScrollTo().performClick()
        assertEquals("not twice", 1, done.size)
        ui = ui.copy(connecting = false, problem = ConnectProblem.NOT_SECURE)
        composeRule.onNodeWithText(text(R.string.server_not_secure)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.server_connect)).performScrollTo().performClick()
        assertEquals("what was typed is still there", listOf("connect music.test sam sesame"), done.distinct())
        ConnectProblem.entries.forEach { ui = ui.copy(problem = it) }
        composeRule.waitForIdle()
    }

    @Test
    fun aConnectedServerShowsItsNameNeverAPasswordAndAsksBeforeItGoes() {
        ui = MusicServerUiState(known = true, server = MusicServer("https://music.test", "sam"))
        show()
        composeRule.onNodeWithText("https://music.test").assertIsDisplayed()
        composeRule.onNodeWithText("sam").assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.server_password)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.server_disconnect)).performClick()
        assertTrue(done.isEmpty())
        composeRule.onNode(hasText(text(R.string.server_disconnect)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("disconnect"), done)
    }

    @Test
    fun downloadsHaveASwitchAndAreRemovedOnlyAfterAsking() {
        composeRule.setContent {
            OpenTuneTheme {
                DownloadSettingsContent(DownloadSettingsUi(false, 12, 340_000_000), PaddingValues(), {}, { done += "mobile $it" }, { done += "remove" })
            }
        }
        composeRule.onNodeWithText(text(R.string.downloads_on_mobile)).performClick()
        composeRule.onNodeWithText(text(R.string.downloads_remove_all)).performClick()
        composeRule.onNodeWithText(text(R.string.downloads_remove_all_detail)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.downloads_remove_confirm)).performClick()
        assertEquals(listOf("mobile true", "remove"), done)
    }

    @Test
    fun importsSayHowFarTheyAreAndOfferWhatCanBeDone() {
        val songs = listOf("Hollow", "Amber", "Dune").map { ImportedSong(it, "Idris") }
        var files by mutableStateOf(LibraryFilesUi(listOf(PlaylistImport("1", "Late", songs, null))))
        val actions = LibraryFilesActions(
            {}, { done += "save" }, { done += "add" }, { done += "spotify" },
            { done += "start $it" }, { done += "stop" }, { done += "again $it" }, { done += "discard $it" },
        )
        composeRule.setContent { OpenTuneTheme { LibraryFilesContent(files, PaddingValues(), actions) } }
        fun press(words: Int) = composeRule.onNodeWithText(text(words)).performScrollTo().performClick()
        listOf(R.string.files_save, R.string.files_add, R.string.import_choose, R.string.import_start).forEach(::press)
        files = files.copy(work = ImportWork("1"))
        composeRule.onNodeWithText("Looking for songs: 0 of 3").performScrollTo().assertIsDisplayed()
        press(R.string.import_stop)
        files = LibraryFilesUi(
            listOf(PlaylistImport("1", "Late", listOf(songs[0].copy(state = ImportState.ADDED)) + songs.drop(1), null)),
            ImportWork(stopped = ImportStop.NO_ANSWER),
        )
        composeRule.onNodeWithText(text(R.string.import_no_answer)).performScrollTo().assertIsDisplayed()
        press(R.string.import_continue)
        files = LibraryFilesUi(listOf(PlaylistImport("1", "Late", songs.map { it.copy(state = ImportState.NOT_FOUND) }, null)))
        composeRule.onNodeWithText("Amber, Idris").performScrollTo().assertIsDisplayed()
        press(R.string.import_look_again)
        press(R.string.import_discard)
        assertEquals(listOf("save", "add", "spotify", "start 1", "stop", "start 1", "again 1", "discard 1"), done)
        FileTask.entries.forEach { task -> FileOutcome.entries.forEach { files = LibraryFilesUi(told = task to it) } }
        composeRule.waitForIdle()
    }

    private fun show() = composeRule.setContent {
        OpenTuneTheme {
            MusicServerContent(ui, PaddingValues(), {}, { address, name, password -> done += "connect $address $name $password" }, { done += "disconnect" })
        }
    }

    private fun field(label: Int) = composeRule.onNode(hasText(text(label)) and hasSetTextAction())

    private fun text(id: Int) = composeRule.activity.getString(id)
}
