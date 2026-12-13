package com.opentune.app.ui.theme

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of the colours, type and icons to the app's `files/captures/`, to look at by hand.
 * Skipped unless run with `-e melofyCapture true`.
 */
@RunWith(AndroidJUnit4::class)
class FoundationsCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureBothThemes() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        var dark by mutableStateOf(true)
        composeRule.setContent { OpenTuneTheme(darkTheme = dark) { FoundationsSpecimen() } }
        save("foundations-dark")
        dark = false
        save("foundations-light")
    }

    private fun save(name: String) {
        composeRule.waitForIdle()
        val image = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val folder = File(composeRule.activity.filesDir, "captures").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
