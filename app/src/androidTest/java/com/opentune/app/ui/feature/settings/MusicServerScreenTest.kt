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
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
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
        composeRule.onNodeWithText(text(R.string.server_disconnect)).performScrollTo().performClick()
        assertTrue(done.isEmpty())
        composeRule.onNode(hasText(text(R.string.server_disconnect)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("disconnect"), done)
    }

    @Test
    fun connectedIsOnlySaidOnceTheServerHasAnswered() {
        ui = MusicServerUiState(known = true, server = MusicServer("https://music.test", "sam"))
        show()
        composeRule.onNodeWithText(text(R.string.server_checking)).assertIsDisplayed()
        composeRule.onAllNodesWithText(text(R.string.server_connected)).assertCountEquals(0)
        ui = ui.copy(check = ServerCheck.Fails(ConnectProblem.UNREACHABLE))
        composeRule.onAllNodesWithText(text(R.string.server_connected)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.server_unreachable), substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.server_not_answering)).performClick()
        assertEquals(listOf("check"), done)
        ui = ui.copy(check = ServerCheck.Answers)
        composeRule.onNodeWithText(text(R.string.server_connected)).assertIsDisplayed()
    }

    @Test
    fun aConnectedServerLeadsOnToLossless() {
        ui = MusicServerUiState(true, MusicServer("https://music.test", "sam"), check = ServerCheck.Answers, quality = PlaybackSettings())
        show()
        composeRule.onNodeWithText(text(R.string.server_lossless_off)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.server_lossless_choose)).performScrollTo().performClick()
        ui = ui.copy(quality = PlaybackSettings(wifiQuality = QualityChoice.LOSSLESS))
        composeRule.onAllNodesWithText(text(R.string.server_lossless_choose)).assertCountEquals(0)
        composeRule.onNodeWithText(text(R.string.server_lossless_on)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.server_quality)).performScrollTo().performClick()
        assertEquals(listOf("lossless", "sound"), done)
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
    fun copiesAndTheWayToSpotifysFileCanBePressed() {
        var files by mutableStateOf(LibraryFilesUi())
        val actions = LibraryFilesActions({}, { done += "save" }, { done += "add" }, { done += "spotify" })
        composeRule.setContent { OpenTuneTheme { LibraryFilesContent(files, PaddingValues(), actions) } }
        listOf(R.string.files_save, R.string.files_add, R.string.import_title).forEach {
            composeRule.onNodeWithText(text(it)).performScrollTo().performClick()
        }
        assertEquals(listOf("save", "add", "spotify"), done)
        CopyTask.entries.forEach { task -> FileOutcome.entries.forEach { files = LibraryFilesUi(told = task to it) } }
        composeRule.waitForIdle()
    }

    private fun show() = composeRule.setContent {
        OpenTuneTheme {
            val actions = ServerActions(
                onConnect = { address, name, password -> done += "connect $address $name $password" },
                onDisconnect = { done += "disconnect" },
                onCheckAgain = { done += "check" },
                onLosslessOnWifi = { done += "lossless" },
                onSound = { done += "sound" },
            )
            MusicServerContent(ui, PaddingValues(), actions)
        }
    }

    private fun field(label: Int) = composeRule.onNode(hasText(text(label)) and hasSetTextAction())

    private fun text(id: Int) = composeRule.activity.getString(id)
}
