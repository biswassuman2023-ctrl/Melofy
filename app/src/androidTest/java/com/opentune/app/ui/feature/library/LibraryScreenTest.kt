package com.opentune.app.ui.feature.library

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.R
import com.opentune.app.ui.theme.OpenTuneTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Library before Phase 5: one honest sentence and the way to Search. */
@RunWith(AndroidJUnit4::class)
class LibraryScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun itSaysNothingIsSavedYetAndLeadsToSearch() {
        var found = false
        composeRule.setContent { OpenTuneTheme { LibraryScreen(PaddingValues(), onFindSong = { found = true }) } }
        composeRule.onNode(hasText(text(R.string.destination_library)) and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.library_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.library_empty_detail)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.queue_find_song)).performClick()
        assertTrue(found)
    }

    @Test
    fun withVeryLargeTextTheWayToSearchCanStillBeReached() {
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(2f)) {
                OpenTuneTheme(darkTheme = false) { LibraryScreen(PaddingValues(), onFindSong = {}) }
            }
        }
        composeRule.onNodeWithText(text(R.string.queue_find_song)).performScrollTo().assertIsDisplayed()
    }

    private fun text(id: Int) = composeRule.activity.getString(id)
}
