package com.opentune.app.ui.glass

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.opentune.app.ui.components.LocalImageLoader
import com.opentune.app.ui.theme.EffectsPolicy
import com.opentune.app.ui.theme.OpenTuneTheme
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of the glass to the app's `files/captures/`, to look at by hand. Skipped unless
 * run with `-e melofyCapture true`.
 */
@RunWith(AndroidJUnit4::class)
class GlassCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun captureGlass() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        val covers = SpecimenCovers(composeRule.activity)
        val lights = covers.songs.dropLast(1).indices.map { covers.light(it) }
        val images = ImageLoader(composeRule.activity)
        var look by mutableStateOf(Look("", dark = true) { })
        composeRule.setContent {
            CompositionLocalProvider(LocalImageLoader provides images) {
                OpenTuneTheme(look.dark, EffectsPolicy(solidPanels = look.solid), look.cover?.let { lights[it].colours }) {
                    look.content()
                }
            }
        }
        for (dark in listOf(true, false)) {
            val theme = if (dark) "dark" else "light"
            lights.forEachIndexed { index, light ->
                look = Look("dock$index-$theme", dark, cover = index) { DockSpecimen(covers.songs, light) }
                save(look.name)
                look = Look("player$index-$theme", dark, cover = index) { PlayerSpecimen(covers.songs[index], light) }
                save(look.name)
            }
            look = Look("solid-$theme", dark, solid = true, cover = 0) { DockSpecimen(covers.songs, lights[0]) }
            save(look.name)
            look = Look("none-$theme", dark) { DockSpecimen(covers.songs, null) }
            save(look.name)
            look = Look("solidplayer-$theme", dark, solid = true, cover = 0) { PlayerSpecimen(covers.songs[0], lights[0]) }
            save(look.name)
        }
    }

    private class Look(
        val name: String,
        val dark: Boolean,
        val solid: Boolean = false,
        val cover: Int? = null,
        val content: @Composable () -> Unit,
    )

    /** A picture of the real screen, because only that has the blur in it. */
    private fun save(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(SETTLE_MILLIS)
        composeRule.waitForIdle()
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val folder = File(composeRule.activity.filesDir, "captures").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        /** For covers to be read from disk, and the fade after a change. */
        const val SETTLE_MILLIS = 900L
    }
}
