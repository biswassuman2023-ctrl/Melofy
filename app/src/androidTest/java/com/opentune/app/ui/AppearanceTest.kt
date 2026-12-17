package com.opentune.app.ui

import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.ui.theme.openTuneColors
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The saved theme on the real main screen: its background and its system bar icons. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AppearanceTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject
    lateinit var appearance: AppearanceRepository

    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() = hilt.inject()

    /** Android 12 and later remember the theme per app, so it must not leak into other tests. */
    @After
    fun tearDown() {
        choose(ThemeChoice.SYSTEM)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        SystemClock.sleep(500)
        scenario.close()
    }

    @Test
    fun theSavedThemeIsUsedFromTheStart() {
        choose(ThemeChoice.DARK)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        awaitTheme(dark = true)
    }

    @Test
    fun changingTheThemeChangesTheScreenAndItsSystemBars() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        choose(ThemeChoice.LIGHT)
        awaitTheme(dark = false)
        choose(ThemeChoice.DARK)
        awaitTheme(dark = true)
        choose(ThemeChoice.LIGHT)
        awaitTheme(dark = false)
    }

    private fun choose(theme: ThemeChoice) = runBlocking { appearance.update { it.copy(theme = theme) } }

    private fun awaitTheme(dark: Boolean) {
        val field = openTuneColors(dark).field
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MS
        var last = ""
        while (SystemClock.uptimeMillis() < deadline) {
            val background = screenColor()
            val darkIcons = hasDarkStatusIcons()
            if (background.isCloseTo(field) && darkIcons == !dark) return
            last = "background ${Integer.toHexString(background.toArgb())}, dark status icons $darkIcons"
            SystemClock.sleep(100)
        }
        assertTrue("wanted dark=$dark, got $last", false)
    }

    /** A point near the left edge, below the patch of light at the top, where there is only background. */
    private fun screenColor(): Color {
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        return Color(screen.getPixel(screen.width / 20, screen.height * 6 / 10))
    }

    private fun hasDarkStatusIcons(): Boolean {
        var dark = false
        scenario.onActivity { dark = WindowCompat.getInsetsController(it.window, it.window.decorView).isAppearanceLightStatusBars }
        return dark
    }

    private fun Color.isCloseTo(other: Color) =
        abs(red - other.red) < 0.02f && abs(green - other.green) < 0.02f && abs(blue - other.blue) < 0.02f

    private companion object {
        const val TIMEOUT_MS = 10_000L
    }
}
