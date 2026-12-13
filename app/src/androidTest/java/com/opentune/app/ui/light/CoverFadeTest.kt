package com.opentune.app.ui.light

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.ui.colorAt
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneColors
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.openTuneColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The app's colours and background when the song changes. */
@RunWith(AndroidJUnit4::class)
class CoverFadeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val red = light(Color.Red, hue = 29f)
    private val blue = light(Color.Blue, hue = 264f)
    private val green = light(Color.Green, hue = 142f)

    private var cover by mutableStateOf<CoverLight?>(red)
    private var dark by mutableStateOf(true)
    private lateinit var colors: OpenTuneColors

    @Test
    fun coloursFadeToTheNewCoverIn520Milliseconds() {
        show()
        cover = blue
        composeRule.mainClock.advanceTimeBy(260)
        composeRule.waitForIdle()
        assertNotEquals(openTuneColors(true, red.colours).field, colors.field)
        assertNotEquals(openTuneColors(true, blue.colours).field, colors.field)
        composeRule.mainClock.advanceTimeBy(340)
        composeRule.waitForIdle()
        assertEquals(openTuneColors(true, blue.colours), colors)
    }

    @Test
    fun withLessMotionTheFadeIsShort() {
        show(EffectsPolicy(lessMotion = true))
        cover = blue
        composeRule.mainClock.advanceTimeBy(280)
        composeRule.waitForIdle()
        assertEquals(openTuneColors(true, blue.colours), colors)
    }

    @Test
    fun anotherThemeTakesEffectAtOnce() {
        show()
        dark = false
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(openTuneColors(false, red.colours), colors)
    }

    @Test
    fun aFadeCutShortStillEndsOnTheLastCover() {
        show()
        cover = blue
        composeRule.mainClock.advanceTimeBy(200)
        cover = green
        composeRule.mainClock.advanceTimeBy(700)
        composeRule.waitForIdle()
        val seen = composeRule.onNodeWithTag(SCREEN).colorAt(0.5f, 0.5f)
        assertTrue("$seen isn't green", seen.green > seen.red + 0.05f && seen.green > seen.blue + 0.05f)
        assertEquals(openTuneColors(true, green.colours), colors)
    }

    @Test
    fun withoutACoverNothingIsColoured() {
        show()
        cover = null
        composeRule.mainClock.advanceTimeBy(700)
        composeRule.waitForIdle()
        val seen = composeRule.onNodeWithTag(SCREEN).colorAt(0.5f, 0.9f)
        assertEquals(seen.red, seen.blue, 0.03f)
        assertEquals(openTuneColors(true), colors)
    }

    private fun show(effects: EffectsPolicy = EffectsPolicy()) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            OpenTuneTheme(dark, effects, cover?.colours) {
                colors = OpenTuneTheme.colors
                AmbientBackground(rememberAmbientLight(cover), Modifier.fillMaxSize().testTag(SCREEN)) { }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun light(color: Color, hue: Float): CoverLight {
        val picture = ImageBitmap(16, 16)
        Canvas(picture).drawRect(0f, 0f, 16f, 16f, Paint().apply { this.color = color })
        return CoverLight(CoverColours(hue, chroma = 0.2f), picture, brightest = 0.5f, darkest = 0.5f)
    }

    private companion object {
        const val SCREEN = "screen"
    }
}
