package com.opentune.app.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SourceFormat
import com.opentune.app.playback.sound.PlayingFormat
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FormatLabelsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var playing by mutableStateOf<PlayingFormat?>(null)
    private val flac = PlayingFormat(SongId("a"), "FLAC", lossless = true, bitrate = null, sampleRate = 96_000, bitDepth = 24)

    @Test
    fun onlyTheLoadedSongIsMarkedAndOnlyWhenItsSoundIsLossless() {
        composeRule.setContent {
            OpenTuneTheme {
                CompositionLocalProvider(LocalPlayingFormat provides { playing }) {
                    SongRow("Hollow", "Idris", null, {}, {}, format = playingFormatOf(SongId("a")), fromOwnServer = true)
                }
            }
        }
        // What the server says of its files is never a badge.
        composeRule.onNodeWithText(text(R.string.song_on_own_server), substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithContentDescription("FLAC", substring = true, useUnmergedTree = true).assertCountEquals(0)
        playing = flac
        composeRule.onNodeWithContentDescription("FLAC, lossless, 24-bit, 96 kHz", useUnmergedTree = true).assertIsDisplayed()
        playing = flac.copy(songId = SongId("b"))
        composeRule.onAllNodesWithContentDescription("FLAC", substring = true, useUnmergedTree = true).assertCountEquals(0)
        playing = flac.copy(codec = "MP3", lossless = false, bitDepth = null)
        composeRule.onAllNodesWithContentDescription("MP3", substring = true, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("MP3", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun whatASourceSaysIsNeverCalledLossless() {
        val resources = composeRule.activity.resources
        assertEquals("FLAC, 24-bit, 96 kHz, about 2800 kbps", SourceFormat("FLAC", 24, 96_000, 2_800_000).describe(resources))
        assertEquals("FLAC", SourceFormat("FLAC").describe(resources))
        assertNull(SourceFormat().describe(resources))
        assertNull(PlayingFormat(SongId("a"), null, false, null, null, null).describe(resources))
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
