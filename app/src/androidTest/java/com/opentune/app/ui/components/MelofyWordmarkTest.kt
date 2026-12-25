package com.opentune.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pressing the wordmark. With `-e melofyCapture true` every step is saved to `files/captures/`. */
@RunWith(AndroidJUnit4::class)
class MelofyWordmarkTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val arguments = InstrumentationRegistry.getArguments()

    @Test
    fun aPressDyesTheRibbonAndFourLeadBackToPink() {
        show(dark = true)
        val pink = picture()
        repeat(4) { press ->
            tap()
            film("dark-$press")
            composeRule.mainClock.advanceTimeBy(2_000)
            if (press < 3) assertFalse("press $press changed the colour", picture().sameAs(pink))
        }
        assertTrue("back to pink", picture().sameAs(pink))
    }

    @Test
    fun theLineRunsThroughAllThreeLetters() {
        val line = RibbonLine()
        assertTrue("l, o and f: ${line.ring}, ${line.rising}, ${line.end}", line.ring in 180f..220f && line.rising - line.ring in 240f..280f && line.end - line.rising in 190f..230f)
    }

    @Test
    fun pressesDontWaitForEachOther() {
        show(dark = false)
        val pink = picture()
        repeat(3) {
            tap()
            composeRule.mainClock.advanceTimeBy(200)
        }
        film("light-chase")
        composeRule.mainClock.advanceTimeBy(3_000)
        tap()
        composeRule.mainClock.advanceTimeBy(3_000)
        assertTrue("four colours, one round", picture().sameAs(pink))
    }

    @Test
    fun withLessMotionTheColourOnlyFades() {
        show(dark = true, effects = EffectsPolicy(lessMotion = true))
        val pink = picture()
        tap()
        composeRule.mainClock.advanceTimeBy(400)
        assertFalse(picture().sameAs(pink))
    }

    private fun show(dark: Boolean, effects: EffectsPolicy = EffectsPolicy()) {
        composeRule.setContent {
            OpenTuneTheme(darkTheme = dark, effects = effects) {
                Box(Modifier.testTag("stage").background(OpenTuneTheme.colors.solid).padding(12.dp)) { MelofyWordmark(Modifier.width(if (arguments.getString("melofyCapture") == "true") 340.dp else 118.dp)) }
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
    }

    private fun tap() = composeRule.onNodeWithTag(WORDMARK_TAG).performTouchInput { click() }

    private fun film(name: String) {
        if (arguments.getString("melofyCapture") != "true") return
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "captures").apply { mkdirs() }
        repeat(18) { frame ->
            composeRule.mainClock.advanceTimeBy(64)
            File(folder, "wordmark-$name-%02d.png".format(frame)).outputStream().use { picture().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun picture(): Bitmap = composeRule.onNodeWithTag("stage").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
}
