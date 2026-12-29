package com.opentune.app.ui.feature.update

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.domain.model.AppUpdate
import com.opentune.app.domain.model.UpdateCheck
import com.opentune.app.domain.model.UpdateProblem
import com.opentune.app.domain.model.UpdateStage
import com.opentune.app.domain.model.UpdateState
import com.opentune.app.testing.FakeAppUpdates
import com.opentune.app.ui.checkScreenAccessibility
import com.opentune.app.ui.enableScreenAccessibilityChecks
import com.opentune.app.ui.openSettings
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import java.io.File
import javax.inject.Inject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The card about a newer Melofy in the real app, over a fake that asks nobody and installs nothing. */
@HiltAndroidTest
class UpdateCardTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var updates: FakeAppUpdates

    private val known = UpdateState(
        UpdateCheck.UP_TO_DATE,
        AppUpdate("9.9", listOf("Finds songs faster", "A calmer player"), 11_000_000),
    )

    @Before
    fun setUp() = hilt.inject()

    @Test
    fun itComesUpFetchesAndLeadsToTheInstaller() {
        comeUp()
        composeRule.onNodeWithText(text(R.string.update_title, "9.9")).assertIsDisplayed()
        composeRule.onNodeWithText("Finds songs faster", substring = true).assertIsDisplayed()
        press(R.string.update_action)
        assertEquals(1, updates.downloads)
        updates.state.value = known.copy(stage = UpdateStage.Downloading(0.4f))
        composeRule.onNodeWithText(text(R.string.update_downloading)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.update_action)).assertDoesNotExist()
        updates.state.value = known.copy(stage = UpdateStage.Ready)
        // Android is asked without another press, and again when Install is pressed.
        composeRule.waitUntil(5_000) { updates.installs == 1 }
        press(R.string.update_install)
        composeRule.waitUntil(5_000) { updates.installs == 2 }
    }

    @Test
    fun laterPutsItAwayAndIsRemembered() {
        comeUp()
        press(R.string.update_later)
        gone()
        composeRule.waitUntil(5_000) { updates.laters == 1 }
    }

    @Test
    fun backPutsItAwayAndStaysInTheApp() {
        comeUp()
        pressBack()
        gone()
        composeRule.onNodeWithText(text(R.string.destination_home)).assertExists()
    }

    @Test
    fun whatWentWrongIsSaidAndCanBeTriedAgain() {
        comeUp()
        mapOf(
            UpdateProblem.CONNECTION to R.string.update_no_connection,
            UpdateProblem.NO_SPACE to R.string.update_no_space,
            UpdateProblem.DAMAGED to R.string.update_damaged,
            UpdateProblem.INSTALLER to R.string.update_no_installer,
        ).forEach { (problem, words) ->
            updates.state.value = known.copy(stage = UpdateStage.Failed(problem))
            composeRule.onNodeWithText(text(words)).assertIsDisplayed()
        }
        press(R.string.update_again)
        assertEquals(1, updates.downloads)
    }

    @Test
    fun aboutLooksAndCanStopLooking() {
        composeRule.openSettings { text(it) }
        press(R.string.settings_about)
        press(R.string.update_look)
        composeRule.waitUntil(5_000) { true in updates.checks }
        updates.state.value = UpdateState(UpdateCheck.UP_TO_DATE)
        composeRule.onNodeWithText(text(R.string.update_newest)).assertExists()
        composeRule.onNode(isToggleable()).performScrollTo().assertIsOn().performClick()
        composeRule.waitUntil(5_000) { !updates.looksByItself.value }
    }

    @Test
    fun itCanBeReadAndPressedByEverybody() {
        composeRule.enableScreenAccessibilityChecks()
        comeUp()
        listOf(UpdateStage.Offered, UpdateStage.Ready, UpdateStage.Failed(UpdateProblem.CONNECTION)).forEach {
            updates.state.value = known.copy(stage = it)
            composeRule.waitForIdle()
            composeRule.checkScreenAccessibility()
        }
    }

    @Test
    fun capture() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("melofyCapture") == "true")
        comeUp()
        mapOf(
            "offered" to UpdateStage.Offered,
            "downloading" to UpdateStage.Downloading(0.42f),
            "ready" to UpdateStage.Ready,
            "failed" to UpdateStage.Failed(UpdateProblem.CONNECTION),
        ).forEach { (name, stage) ->
            updates.state.value = known.copy(stage = stage)
            composeRule.waitForIdle()
            val folder = File(composeRule.activity.filesDir, "captures").apply { mkdirs() }
            val picture = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(folder, "update-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun comeUp() {
        updates.state.value = known
        composeRule.waitForIdle()
        composeRule.activityRule.scenario.onActivity { ViewModelProvider(it)[UpdateViewModel::class.java].lookNow() }
        composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasText(text(R.string.update_title, "9.9"))).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
    }

    private fun gone() = composeRule.waitUntil(5_000) {
        composeRule.onAllNodes(hasText(text(R.string.update_title, "9.9"))).fetchSemanticsNodes().isEmpty()
    }

    private fun press(id: Int) {
        composeRule.onNodeWithText(text(id)).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun text(id: Int, vararg with: Any) = composeRule.activity.getString(id, *with)
}
