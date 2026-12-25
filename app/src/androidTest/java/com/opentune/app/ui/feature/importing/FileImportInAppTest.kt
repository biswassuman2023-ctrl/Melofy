package com.opentune.app.ui.feature.importing

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.PlaylistImportRepository
import com.opentune.app.domain.repository.UserPlaylistRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.ShelfOfSongs
import com.opentune.app.testing.ShelfOfSongs.Companion.song
import com.opentune.app.testing.SpotifyExport
import com.opentune.app.testing.SpotifyExport.track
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
 * Playlists from Spotify's file in the real app, over the real Room and a [ShelfOfSongs]. Android's own
 * file screen isn't opened; the file is read the way its answer is. With `-e melofyCapture true` (and
 * `-e melofyTheme DARK|LIGHT`) it saves pictures to `files/captures/`.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class FileImportInAppTest {

    @Module
    @InstallIn(SingletonComponent::class)
    object Source {
        @Provides
        @Singleton
        fun shelf() = ShelfOfSongs()

        @Provides
        @IntoSet
        fun catalog(shelf: ShelfOfSongs): CatalogProvider = shelf
    }

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var shelf: ShelfOfSongs
    @Inject lateinit var playlists: UserPlaylistRepository
    @Inject lateinit var imports: PlaylistImportRepository
    @Inject lateinit var appearance: AppearanceRepository

    private val device = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()

    @Before
    fun setUp() {
        hilt.inject()
        val theme = ThemeChoice.entries.firstOrNull { it.name == arguments.getString("melofyTheme") } ?: ThemeChoice.DARK
        runBlocking { appearance.update { it.copy(theme = theme) } }
        player.state.value = UiFixtures.nothingQueued()
        val covers = SpecimenCovers(device.targetContext).songs.map { it.cover }
        shelf.songs = NAMES.mapIndexed { index, name -> song(name, cover = covers[index % 4]) } +
            song("Glasshouse (Live at the Pier)", album = "Pier Nights", seconds = 260, cover = covers[1]) +
            song("Glasshouse (Remastered 2019)", album = "Glasshouse", seconds = 214, cover = covers[2]) +
            song("Paper Moons", "Low Signal", "Paper Moons", 187, covers[3])
    }

    @Test
    fun aFileBecomesAPlaylistTheUserHasChecked() {
        openFiles()
        shoot("1-file")
        read(night(), SpotifyExport.playlist("Morning Run", List(40) { track("Mile $it") }))
        awaitText("Night Drive")
        scrollTo("Morning Run")
        shoot("2-playlists")
        press(composeRule.onNodeWithText("Night Drive"))
        awaitText("Find 10 songs")
        shoot("3-preview")
        assertTrue("nobody was asked yet", shelf.asked.isEmpty())
        shelf.wait = 500
        press(composeRule.onNodeWithText("Find 10 songs"))
        awaitText("Looking for songs: 3 of 10")
        shoot("4-matching", still = false)
        shelf.wait = 0
        awaitText("Import 8 songs")
        shoot("5-found")
        scrollTo("Night Bus Home")
        shoot("6-songs")
        scrollTo("Not found: 2")
        filter("Not found: 2")
        awaitText("Lantern Street")
        scrollTo("Lantern Street")
        shoot("7-not-found")
        filter("To check: 1")
        scrollTo("Glasshouse")
        press(composeRule.onNodeWithText("Glasshouse"))
        awaitText(string(R.string.file_why_check))
        shoot("8-choose")
        press(composeRule.onNodeWithText("Glasshouse (Remastered 2019)"))
        // The one that isn't there under its name is found by hand.
        scrollTo("Not found: 2")
        filter("Not found: 2")
        scrollTo("Kitchen Song")
        press(composeRule.onNodeWithText("Lantern Street"))
        awaitText(string(R.string.file_search_nothing))
        type("Paper Moons")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        awaitText("Low Signal", part = true)
        shoot("9-by-hand")
        press(composeRule.onNode(hasText("Low Signal", substring = true) and hasClickAction()))
        scrollTo("Import 10 songs")
        assertTrue("nothing is added before it is asked for", names().isEmpty())
        press(composeRule.onNodeWithText("Import 10 songs"))
        awaitText(string(R.string.link_done))
        shoot("a-done")
        scrollTo(string(R.string.link_forget))
        shoot("b-not-added")
        scrollTo(string(R.string.link_open_playlist))
        press(R.string.link_open_playlist)
        awaitScreen(R.string.playlist_pane)
        awaitText("Night Bus Home")
        shoot("c-playlist")
        val songs = runBlocking {
            val id = (playlists.playlists().first() as AppResult.Success).value.single().id
            (playlists.playlist(id).first() as AppResult.Success).value!!.songs.map { it.title }
        }
        assertEquals(NAMES.take(3) + "Glasshouse (Remastered 2019)" + NAMES.drop(3) + "Paper Moons", songs)
        Espresso.pressBack()
        awaitScreen(R.string.destination_library)
        assertEquals(listOf("Night Drive"), names())
    }

    @Test
    fun backLeadsStepByStepAndASongCanBeLeftOut() {
        openFiles()
        read(night())
        press(composeRule.onNodeWithText("Night Drive"))
        awaitText("Find 10 songs")
        scrollTo("Night Bus Home")
        press(composeRule.onNode(hasContentDescription("Include Night Bus Home")))
        scrollTo("Find 9 songs")
        press(composeRule.onNodeWithText("Find 9 songs"))
        awaitText("Import 7 songs")
        scrollTo("To check: 1")
        filter("To check: 1")
        scrollTo("Glasshouse")
        press(composeRule.onNodeWithText("Glasshouse"))
        awaitText(string(R.string.file_why_check))
        Espresso.pressBack()
        awaitText("Glasshouse")
        press(composeRule.onNodeWithText("Glasshouse"))
        scrollTo(string(R.string.file_leave_out))
        press(R.string.file_leave_out)
        awaitText("Import 7 songs")
        Espresso.pressBack()
        awaitText(string(R.string.file_heading))
        awaitText("Night Drive")
        press(R.string.import_route_link)
        awaitText(string(R.string.link_heading))
        press(R.string.import_route_file)
        Espresso.pressBack()
        awaitScreen(R.string.destination_library)
    }

    @Test
    fun itsPagesPassTheAccessibilityChecks() {
        openFiles()
        check()
        read(night())
        press(composeRule.onNodeWithText("Night Drive"))
        awaitText("Find 10 songs")
        // Each page at its end, where nothing passes behind the dock.
        scrollTo("Kitchen Song")
        scrollToTheEnd()
        check()
        scrollTo("Find 10 songs")
        press(composeRule.onNodeWithText("Find 10 songs"))
        awaitText("Import 8 songs")
        scrollTo("Kitchen Song")
        scrollToTheEnd()
        check()
        scrollTo("To check: 1")
        filter("To check: 1")
        scrollTo("Glasshouse")
        press(composeRule.onNodeWithText("Glasshouse"))
        awaitText(string(R.string.file_why_check))
        scrollTo(string(R.string.file_leave_out))
        check()
        Espresso.pressBack()
        scrollTo("Import 8 songs")
        press(composeRule.onNodeWithText("Import 8 songs"))
        awaitText(string(R.string.link_done))
        scrollTo(string(R.string.link_forget))
        check()
    }

    private fun check() {
        composeRule.enableScreenAccessibilityChecks()
        composeRule.checkScreenAccessibility()
        composeRule.pauseScreenAccessibilityChecks()
    }

    private fun openFiles() {
        composeRule.onNode(isTab(string(R.string.destination_library))).performClick()
        awaitScreen(R.string.destination_library)
        press(R.string.link_title)
        awaitScreen(R.string.link_title)
        press(R.string.import_route_file)
        awaitText(string(R.string.file_heading))
    }

    /** Eight songs that are there, one only as other versions, one that isn't, and what isn't a song. */
    private fun night() = SpotifyExport.playlist(
        "Night Drive",
        NAMES.take(3).map { track(it) } + track("Glasshouse", album = "Glasshouse") + SpotifyExport.EPISODE + NAMES.drop(3).map { track(it) } +
            track("Lantern Street") + track(NAMES[0]) + SpotifyExport.LOCAL,
    )

    private fun read(vararg playlists: String) {
        val folder = File(device.targetContext.cacheDir, "test-spotify").apply { mkdirs() }
        runBlocking { imports.read(listOf(SpotifyExport.zip(folder, "Playlist1.json" to SpotifyExport.json(*playlists)))) }
        folder.deleteRecursively()
        // The page hears of it from the database a moment later.
        composeRule.waitUntil(TIMEOUT) { runCatching { scrollTo("Night Drive") }.isSuccess }
    }

    private fun names() = runBlocking { (playlists.playlists().first() as AppResult.Success).value.map { it.name } }

    private fun type(words: String) = composeRule.onNode(hasSetTextAction()).performTextReplacement(words)

    private fun press(@StringRes label: Int) = press(composeRule.onNode(hasText(string(label)) and hasClickAction()))

    private fun press(node: androidx.compose.ui.test.SemanticsNodeInteraction) {
        composeRule.waitForIdle()
        node.performClick()
    }

    /** Waits until only the filtered songs are listed: a press while the list changes would meet another song. */
    private fun filter(chip: String) {
        press(composeRule.onNodeWithText(chip))
        composeRule.waitUntil(TIMEOUT) { runCatching { scrollTo(NAMES[1]) }.isFailure }
        composeRule.waitForIdle()
    }

    private fun scrollToTheEnd() {
        composeRule.onNode(hasScrollToNodeAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1_000_000f) }
        composeRule.waitForIdle()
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
        File(folder, "spotify-$tag-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private companion object {
        const val TIMEOUT = 20_000L
        val NAMES = listOf("Night Bus Home", "Slow Desert", "Undertow", "Stay for the Light", "Hollow", "Amber", "Birch", "Low Tide")
    }
}
