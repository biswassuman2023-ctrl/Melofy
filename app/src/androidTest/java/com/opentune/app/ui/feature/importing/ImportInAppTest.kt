package com.opentune.app.ui.feature.importing

import androidx.compose.ui.test.hasContentDescription
import android.content.Intent
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.ShareActivity
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.LinkImportRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.LinkedPlaylists
import com.opentune.app.testing.LinkedPlaylists.Companion.LINK
import com.opentune.app.testing.LinkedPlaylists.Companion.track
import com.opentune.app.testing.LinkedPlaylists.Companion.unavailable
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.checkScreenAccessibility
import com.opentune.app.ui.enableScreenAccessibilityChecks
import com.opentune.app.ui.glass.SpecimenCovers
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isTab
import com.opentune.app.ui.pauseScreenAccessibilityChecks
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A playlist from its link in the real app, over the real Room and [LinkedPlaylists]' pages. With
 * `-e melofyCapture true` (and `-e melofyTheme DARK|LIGHT`) it saves pictures to `files/captures/`.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class ImportInAppTest {

    @Module
    @InstallIn(SingletonComponent::class)
    object Source {
        @Provides
        @Singleton
        fun playlists() = LinkedPlaylists()

        @Provides
        @IntoSet
        fun catalog(playlists: LinkedPlaylists): CatalogProvider = playlists
    }

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var source: LinkedPlaylists
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var imports: LinkImportRepository
    @Inject lateinit var appearance: AppearanceRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()

    @Before
    fun setUp() {
        hilt.inject()
        val theme = ThemeChoice.entries.firstOrNull { it.name == arguments.getString("melofyTheme") } ?: ThemeChoice.DARK
        runBlocking { appearance.update { it.copy(theme = theme) } }
        player.state.value = UiFixtures.nothingQueued()
        val songs = SpecimenCovers(device.targetContext).songs
        source.head = source.head.copy(artworkUrl = songs[0].cover)
        source.tracks = List(212) { songs[it % 4].run { track(it, NAMES.getOrElse(it) { n -> "Side street $n" }, artist, cover) } } +
            unavailable("Paper Moons") + unavailable("Last Ferry") + track(0, NAMES[0])
    }

    @Test
    fun aPastedLinkBecomesAPlaylistInTheLibrary() {
        source.wait = 1_200
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        awaitScreen(R.string.destination_library)
        shoot("1-entry")
        press(R.string.link_title)
        awaitScreen(R.string.link_title)
        type(LINK)
        shoot("2-link")
        press(R.string.link_find)
        awaitText(string(R.string.link_opening))
        shoot("3-opening", still = false)
        awaitText("Reading songs", part = true)
        composeRule.waitUntil(TIMEOUT) { 2 in source.asked }
        shoot("4-reading", still = false)
        awaitText("Import 212 songs")
        shoot("5-preview")
        scrollTo(string(R.string.link_missing))
        shoot("6-preview-end")
        assertTrue("nothing is added before it is asked for", names().isEmpty())
        scrollTo("Import 212 songs")
        composeRule.onNodeWithText("Import 212 songs").performClick()
        awaitText(string(R.string.link_done))
        shoot("7-done")
        press(R.string.link_open_playlist)
        awaitScreen(R.string.playlist_pane)
        awaitText(NAMES[0])
        shoot("8-playlist")
        Espresso.pressBack()
        awaitScreen(R.string.destination_library)
        awaitText("Night Drive")
        shoot("9-library")
        assertEquals(listOf("Night Drive"), names())
        press(R.string.link_title)
        awaitText(string(R.string.link_past))
        shoot("a-imported-before")
        // Its row begins behind the dock.
        composeRule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() }
        composeRule.onNodeWithText("Night Drive").performClick()
        awaitText(string(R.string.link_done))
    }

    @Test
    fun aLinkSharedFromAnotherAppOpensTheImport() {
        awaitScreen(R.string.destination_home)
        device.targetContext.startActivity(
            Intent(device.targetContext, ShareActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Night Drive $LINK").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        awaitScreen(R.string.link_title)
        awaitText("Import 212 songs")
        composeRule.onNode(isTab(string(R.string.destination_library))).assertExists()
        // The page can be left; the playlist waits.
        Espresso.pressBack()
        awaitScreen(R.string.destination_library)
        press(R.string.link_title)
        awaitText("Import 212 songs")
        press(R.string.dialog_cancel)
        awaitText(string(R.string.link_heading))
        assertTrue(names().isEmpty())
    }

    @Test
    fun whatGoesWrongIsSaidAndCanBeTriedAgain() {
        openImport()
        type("https://example.com/playlist?list=PLmelofyTestPlaylist0001")
        press(R.string.link_find)
        awaitText(string(R.string.link_problem_other_site))
        source.trouble = { AppError.NotFound }
        type(LINK)
        press(R.string.link_find)
        awaitText(string(R.string.link_problem_not_there))
        shoot("a-private")
        source.trouble = { page -> AppError.Network.takeIf { page == 3 } }
        press(R.string.link_find)
        awaitText(string(R.string.link_problem_offline))
        awaitText("200 of 215 songs were read", part = true)
        awaitText("Import these 200 songs")
        shoot("b-partly")
        source.trouble = { null }
        press(R.string.search_try_again)
        awaitText("Import 212 songs")
    }

    @Test
    fun anEmptyPlaylistOffersAnother() {
        source.tracks = emptyList()
        openImport()
        type(LINK)
        press(R.string.link_find)
        awaitText(string(R.string.link_empty))
        shoot("c-empty")
        press(R.string.link_another)
        awaitText(string(R.string.link_heading))
    }

    @Test
    fun itsPagesPassTheAccessibilityChecks() {
        openImport()
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
        runBlocking { imports.open(LINK) }
        awaitText("Import 212 songs")
        // At its end: a row behind the dock would be judged by the part still showing.
        scrollTo("Last Ferry")
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
        scrollTo("Import 212 songs")
        press(composeRule.onNodeWithText("Import 212 songs"))
        awaitText(string(R.string.link_done))
        scrollTo(string(R.string.link_forget))
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
    }

    @Test
    fun anImportedPlaylistIsCheckedForChangesAndUpdated() {
        openImport()
        type(LINK)
        press(R.string.link_find)
        awaitText("Import 212 songs")
        composeRule.onNodeWithText("Import 212 songs").performClick()
        awaitText(string(R.string.link_done))
        press(R.string.link_open_playlist)
        awaitScreen(R.string.playlist_pane)
        val songs = SpecimenCovers(device.targetContext).songs
        fun new(number: Int, title: String) = songs[number % 4].run { track(number, title, artist, cover) }
        source.tracks = listOf(new(901, "First Light")) + source.tracks.filter { it.title != "Hollow" && it.title != "Amber" }.reversed() + new(902, "Last Train")
        openCheck()
        awaitText("Add 2 new songs")
        checkAccessibility()
        shoot("r1-changes")
        scrollTo(string(R.string.refresh_gone_title))
        shoot("r2-changes-end")
        scrollTo("Remove 2 songs")
        composeRule.onNodeWithText("Remove 2 songs").performClick()
        scrollTo(string(R.string.refresh_apply))
        press(R.string.refresh_apply)
        awaitText(string(R.string.refresh_done))
        shoot("r3-updated")
        press(R.string.refresh_back)
        awaitScreen(R.string.playlist_pane)
        awaitText("First Light")
        assertEquals(listOf(212), runBlocking { (playlists.playlists().first() as AppResult.Success).value.map { it.songCount } })
        source.trouble = { com.opentune.app.core.common.result.AppError.NotFound }
        openCheck()
        awaitText(string(R.string.refresh_cannot))
        shoot("r4-cannot")
    }

    private fun openCheck() {
        composeRule.waitUntilExactlyOneExists(hasContentDescription(string(R.string.playlist_options)), TIMEOUT)
        composeRule.onNode(hasContentDescription(string(R.string.playlist_options))).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.refresh_title)) and hasClickAction(), TIMEOUT)
        shoot("r0-menu")
        press(R.string.refresh_title)
        awaitScreen(R.string.refresh_title)
    }

    private fun checkAccessibility() {
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
    }

    private fun openImport() {
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        awaitScreen(R.string.destination_library)
        press(R.string.link_title)
        awaitScreen(R.string.link_title)
    }

    private fun names() = runBlocking { (playlists.playlists().first() as AppResult.Success).value.map { it.name } }

    private fun type(words: String) {
        // The page is named before its field is there on a slow phone.
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), TIMEOUT)
        composeRule.onNode(hasSetTextAction()).performTextReplacement(words)
    }

    private fun press(@StringRes label: Int) = press(composeRule.onNode(hasText(string(label)) and hasClickAction()))

    private fun press(node: androidx.compose.ui.test.SemanticsNodeInteraction) {
        composeRule.waitForIdle()
        node.performClick()
    }

    private fun scrollTo(words: String) {
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(words))
        composeRule.waitForIdle()
    }

    private fun awaitScreen(@StringRes name: Int) = composeRule.waitUntilExactlyOneExists(isScreen(string(name)), TIMEOUT)

    private fun awaitText(words: String, part: Boolean = false) = composeRule.waitUntilAtLeastOneExists(hasText(words, substring = part), TIMEOUT)

    private fun shoot(name: String, still: Boolean = true) {
        if (arguments.getString("melofyCapture") != "true") return
        composeRule.waitForIdle()
        Thread.sleep(if (still) 1_200 else 300)
        val image = generateSequence { device.uiAutomation.takeScreenshot() }.take(5).firstNotNullOf { it }
        val tag = arguments.getString("melofyTheme")?.lowercase() ?: "dark"
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "import-$tag-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private companion object {
        const val TIMEOUT = 15_000L
        val NAMES = listOf("Night Bus Home", "Slow Desert", "Undertow", "Stay for the Light", "Hollow", "Amber", "Birch", "Low Tide", "Glass Hours", "Paper Lanterns", "Northbound", "Salt")
    }
}
