package com.opentune.app.ui.shell

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.playback.controller.PlaybackState
import com.opentune.app.playback.controller.PlayerStatus
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.glass.SpecimenCovers
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of the real app around a made-up player to the app's `files/captures/`, to look
 * at by hand. Skipped unless run with `-e melofyCapture true`.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ShellCaptureTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private var occurrence = 0L

    @Test
    fun captureShell() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        hilt.inject()
        val songs = SpecimenCovers(device.targetContext).songs
            .mapIndexed { index, song -> UiFixtures.entry("$index", song.title, song.artist, song.cover) }
            .toTypedArray()
        for (theme in listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)) {
            runBlocking { appearance.update { it.copy(theme = theme) } }
            ActivityScenario.launch(MainActivity::class.java).use { app ->
                val name = theme.name.lowercase()
                save("$name-none", UiFixtures.nothingQueued())
                songs.indices.forEach { save("$name-song$it", UiFixtures.playing(*songs, index = it)) }
                val playing = UiFixtures.playing(*songs)
                save("$name-waiting", playing.copy(status = PlayerStatus.BUFFERING, isPlaying = false))
                val stopped = UiFixtures.problem(songs[0], ++occurrence, stopped = true)
                save("$name-stopped", playing.copy(status = PlayerStatus.IDLE, isPlaying = false, problem = stopped))
                app.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                Thread.sleep(SETTLE_MILLIS)
                save("$name-wide", UiFixtures.playing(*songs, index = 1))
                app.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            }
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
    }

    private fun save(name: String, state: PlaybackState) {
        player.state.value = state
        val image = generateSequence { Thread.sleep(SETTLE_MILLIS); 0 }.take(TRIES)
            .firstNotNullOf { device.uiAutomation.takeScreenshot() }
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "shell-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private companion object {
        /** For a cover to be read and the colours to fade. */
        const val SETTLE_MILLIS = 2_000L

        /** A busy emulator sometimes answers with no picture. */
        const val TRIES = 5
    }
}
