package com.opentune.app.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.testing.FakeCovers
import com.opentune.app.ui.assertNear
import com.opentune.app.ui.colorAt
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArtworkTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val covers = FakeCovers(mapOf("green" to Color.Green.toArgb(), "blue" to Color.Blue.toArgb()))
    private val cover get() = composeRule.onNodeWithTag(COVER)
    private var url by mutableStateOf<String?>(null)

    @Test
    fun aCoverFillsItsSpace() {
        show("green")
        awaitColor(Color.Green)
        assertNear(Color.Green, cover.colorAt(0.02f, 0.98f))
    }

    @Test
    fun aMissingCoverIsTheNameOnColour() {
        show(null)
        val corner = cover.colorAt(0.98f, 0.02f)
        assertTrue("no letters drawn", (0..100).any { x -> cover.colorAt(x / 100f, 0.5f).isFarFrom(corner) })
    }

    @Test
    fun aCoverThatFailsIsTreatedAsMissingAndTheNextOneStillLoads() {
        show("broken")
        composeRule.waitUntil { covers.asked.isNotEmpty() }
        assertTrue(cover.colorAt(0.98f, 0.02f).isFarFrom(Color.Green))
        url = "blue"
        awaitColor(Color.Blue)
    }

    @Test
    fun talkBackPassesOverCovers() {
        show(null)
        composeRule.onAllNodesWithText(NAME).assertCountEquals(0)
    }

    private fun show(first: String?) {
        url = first
        val images = covers.loader(composeRule.activity)
        composeRule.setContent {
            CompositionLocalProvider(LocalImageLoader provides images) {
                OpenTuneTheme(darkTheme = true) {
                    Box(Modifier.size(52.dp).testTag(COVER)) { Artwork(url, NAME, Modifier.size(52.dp)) }
                }
            }
        }
    }

    private fun awaitColor(color: Color) {
        composeRule.waitUntil(5_000) { !cover.colorAt(0.5f, 0.5f).isFarFrom(color) }
    }

    private fun Color.isFarFrom(other: Color) =
        maxOf(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) > 0.2f

    private companion object {
        const val COVER = "cover"
        const val NAME = "Maren Vale"
    }
}
