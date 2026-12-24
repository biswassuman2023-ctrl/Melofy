package com.opentune.app.ui.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SoundScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var ui by mutableStateOf(SoundUiState(PlaybackSettings()))
    private val done = mutableListOf<String>()

    @Test
    fun theServerAndTheSourcesAreOnePressAway() {
        show()
        composeRule.onNodeWithText(text(R.string.sound_sources_about)).performScrollTo().assertIsDisplayed()
        press(R.string.server_connect_one)
        press(R.string.settings_sources)
        assertEquals(listOf("server", "sources"), done)
        ui = ui.copy(server = MusicServer("https://music.test", "sam"))
        composeRule.onNodeWithText("https://music.test").performScrollTo().assertIsDisplayed()
        press(R.string.server_title)
        assertEquals("server", done.last())
    }

    /** Lossless nobody can give is never chosen: it leads to what is missing. */
    @Test
    fun losslessIsChosenOnlyWhenASourceHasIt() {
        show()
        chooseLossless(R.string.quality_lossless_none)
        assertEquals(listOf("server"), done)
        ui = ui.copy(server = MusicServer("https://music.test", "sam"))
        chooseLossless(R.string.quality_lossless_unused)
        assertEquals(listOf("server", "sources"), done)
        ui = ui.copy(losslessExists = true)
        chooseLossless(R.string.quality_lossless_detail)
        assertEquals(listOf("server", "sources", "wifi LOSSLESS"), done)
    }

    private fun chooseLossless(detail: Int) {
        press(R.string.sound_on_wifi)
        composeRule.onNode(hasText(text(detail)) and hasAnyAncestor(isDialog())).performScrollTo().performClick()
    }

    private fun press(id: Int) = composeRule.onNodeWithText(text(id)).performScrollTo().performClick()

    private fun show() = composeRule.setContent {
        OpenTuneTheme {
            val actions = SoundActions(
                onWifiQuality = { done += "wifi $it" },
                onMobileQuality = { done += "mobile $it" },
                onServer = { done += "server" },
                onSources = { done += "sources" },
            )
            SoundContent(ui, actions, PaddingValues())
        }
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
