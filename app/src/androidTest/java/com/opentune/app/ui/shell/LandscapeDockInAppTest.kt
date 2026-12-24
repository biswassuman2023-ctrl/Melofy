package com.opentune.app.ui.shell

import android.content.pm.ActivityInfo
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.data.local.db.OpenTuneDatabase
import com.opentune.app.data.local.entity.SongIdentityEntity
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.testing.UiFixtures.hollow
import com.opentune.app.testing.UiFixtures.nightBus
import com.opentune.app.ui.isScreen
import com.opentune.app.ui.isSearchTab
import com.opentune.app.ui.isTab
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real app turned on its side: the compact dock, and Home and Search around it. Only the app's own
 * activity is turned, so nothing is left turned for other tests. The search source is scripted.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class LandscapeDockInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var database: OpenTuneDatabase
    @Inject lateinit var history: PlayHistoryRepository

    private val dock get() = composeRule.onNodeWithTag(DOCK_TAG).getUnclippedBoundsInRoot()

    @Before
    fun setUp() {
        hilt.inject()
        // Only Melofy's own activity is asked to turn; it is made again on its side. Turning the whole phone
        // (UiAutomation.setRotation, or its rotation settings) was undone or left behind by Android at test and
        // class boundaries: a UiAutomation connection restores, when it closes, the rotation it first saw.
        composeRule.runOnUiThread { composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        if (!awaitTurned(TURN_TIMEOUT)) throw AssertionError("the app never turned: ${turnState()}")
        composeRule.waitForIdle()
    }

    @Test
    fun theCompactDockKeepsClearOfTheSystemBarsAndHoldsTheSong() {
        player.state.value = UiFixtures.playing(nightBus, hollow)
        composeRule.waitUntilExactlyOneExists(isScreen(string(R.string.destination_home)), TIMEOUT)
        val window = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("not turned: $window", window.width > window.height)
        assertEquals(62f, dock.height.value, 1f)
        // 8 dp above the navigation bar, and clear of a bar or cutout at either side.
        val edges = safeEdges()
        assertEquals(8f, (window.bottom - edges.bottom - dock.bottom).value, 1f)
        assertTrue("$dock is under a side bar ($edges)", dock.left >= window.left + edges.left && dock.right <= window.right - edges.right)
        val pause = composeRule.onNode(hasContentDescription(string(R.string.player_pause)) and hasClickAction() and isInDock())
            .getUnclippedBoundsInRoot()
        assertEquals(48f, pause.width.value, 1f)
        assertEquals(48f, pause.height.value, 1f)
        composeRule.onNode(hasContentDescription(string(R.string.player_pause)) and hasClickAction() and isInDock()).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf("playPause"), player.commands)
    }

    @Test
    fun homesCarouselAndRecentlyPlayedCanBeScrolledClearOfTheDock() {
        val titles = listOf("Amber", "Birch", "Cedar", "Dune", "Elm", "Fern")
        runBlocking {
            titles.forEachIndexed { index, title ->
                val id = "r$index"
                database.songIdentityDao().insert(SongIdentityEntity(id, "test", "ref-$id"))
                repeat(if (index < 2) 2 else 1) { history.record(SongDetails(SongId(id), title, "Low Signal")) }
                Thread.sleep(5)
            }
        }
        player.state.value = UiFixtures.paused(nightBus, hollow)
        val card = hasContentDescription("Song 1 of", substring = true)
        composeRule.waitUntilExactlyOneExists(card, TIMEOUT)
        val shown = composeRule.onNode(card).getUnclippedBoundsInRoot()
        assertTrue("$shown is under the status bar", shown.top >= safeEdges().top)
        // Play stands at its foot, so the whole card is above the dock before anything is scrolled.
        assertTrue("$shown is under $dock", shown.bottom <= dock.top)
        scrollToTheEnd()
        val lastRow = composeRule.onNodeWithText(titles[2], useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$lastRow is under $dock", lastRow.bottom <= dock.top)
    }

    @Test
    fun withNothingQueuedThereIsNoDockAndHomesButtonIsReachable() {
        player.state.value = UiFixtures.nothingQueued()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.home_empty_title)), TIMEOUT)
        composeRule.onAllNodesWithTag(DOCK_TAG).assertCountEqualsZero()
        val window = composeRule.onRoot().getUnclippedBoundsInRoot()
        // Below the first screen in landscape: as far as the page scrolls, it is clear of the bars.
        scrollToTheEnd()
        val find = composeRule.onNodeWithText(string(R.string.search_open_settings)).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$find is below the window", find.bottom <= window.bottom - safeEdges().bottom)
    }

    @Test
    fun everySearchResultCanBeScrolledClearOfTheDockAndPressed() {
        player.state.value = UiFixtures.paused(nightBus, hollow)
        composeRule.onNode(isSearchTab(string(R.string.destination_search))).performClick()
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("slow")
        composeRule.onNode(hasSetTextAction()).performImeAction()
        val last = TITLES.last()
        composeRule.waitUntilAtLeastOneExists(hasText(TITLES.first()), TIMEOUT)
        // At rest the top result's name is above the dock (its cover runs on beneath it).
        val top = composeRule.onNodeWithText(TITLES.first(), useUnmergedTree = true).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$top is under $dock", top.bottom <= dock.top)
        // The count, the top result, "More songs", then the other songs: the last is item 2 + (n - 1).
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(TITLES.size + 1)
        composeRule.waitForIdle()
        val row = composeRule.onNode(hasContentDescription(string(R.string.search_more_for, last))).getUnclippedBoundsInRoot()
        assertTrue("$row is under $dock", row.bottom <= dock.top)
        composeRule.onNodeWithText(last).performClick()
        composeRule.waitForIdle()
        assertTrue("pressing $last did ${player.commands}", player.commands.last().startsWith("playNow"))
    }

    /** As a finger would: to the end of the page, as far as it scrolls. */
    private fun scrollToTheEnd() {
        composeRule.onNode(androidx.compose.ui.test.hasScrollAction() and !hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        composeRule.waitForIdle()
    }

    private fun isInDock() = androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(DOCK_TAG))

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCountEqualsZero() =
        assertEquals(0, fetchSemanticsNodes().size)

    /** The room the phone's bars and cutout take at each edge, in dp. */
    private fun safeEdges(): DpRect {
        val activity = composeRule.activity
        val insets = ViewCompat.getRootWindowInsets(activity.window.decorView)!!
            .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val density = activity.resources.displayMetrics.density
        return DpRect((insets.left / density).dp, (insets.top / density).dp, (insets.right / density).dp, (insets.bottom / density).dp)
    }

    /**
     * Waits for the activity made on its side, judged by its own window rather than through Compose: asking
     * Compose waits for it to be idle, and on Android 8 the activity being replaced kept it busy for good.
     */
    private fun awaitTurned(millis: Long): Boolean {
        val until = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < until) {
            val turned = runCatching {
                val activity = composeRule.activity
                val view = activity.window.decorView
                !activity.isFinishing && view.isAttachedToWindow && view.width > view.height
            }.getOrDefault(false)
            if (turned) {
                composeRule.waitForIdle()
                return composeRule.onRoot().getUnclippedBoundsInRoot().let { it.width > it.height }
            }
            Thread.sleep(50)
        }
        return false
    }

    /** What the phone, the system and the app each say about turning, for a failure's message. */
    private fun turnState(): String {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val display = instrumentation.targetContext.getSystemService(android.hardware.display.DisplayManager::class.java)
            .getDisplay(android.view.Display.DEFAULT_DISPLAY)
        val activity = runCatching { composeRule.activity }
        val root = runCatching { composeRule.onRoot().getUnclippedBoundsInRoot().toString() }
        return "display rotation ${display.rotation}, system orientation " +
            "${android.content.res.Resources.getSystem().configuration.orientation}, activity " +
            "${activity.map { "${it.hashCode()} orientation ${it.resources.configuration.orientation} finishing ${it.isFinishing}" }.getOrElse { it.toString() }}, " +
            "root ${root.getOrElse { it.message?.lineSequence()?.first() }}, " +
            "window ${instrumentation.uiAutomation.rootInActiveWindow?.packageName}, " +
            "wm: ${run("dumpsys window displays").lines().filter { line -> listOf("mRotation", "mUserRotation", "OrientationSource", "FixedRotation", "mCurrentFocus", "mFocusedApp").any { it in line } }.joinToString(" | ") { it.trim() }}"
    }

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    /** A search source that always finds the same songs, without the network. */
    @Singleton
    class ListedCatalog @Inject constructor() : CatalogProvider {
        override val id = ProviderId("scripted")
        override val displayName = "Scripted Music"

        override suspend fun checkHealth() = ProviderHealth.Available

        override suspend fun search(query: String, types: Set<SearchType>, limit: Int) =
            AppResult.Success(CatalogSearchPage(songs = TITLES.mapIndexed { index, title -> song("s$index", title) }))
    }

    @Module
    @InstallIn(SingletonComponent::class)
    object ListedCatalogModule {
        @Provides
        @IntoSet
        fun catalog(source: ListedCatalog): CatalogProvider = source
    }

    companion object {
        private fun run(command: String): String {
            val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            return android.os.ParcelFileDescriptor.AutoCloseInputStream(output).bufferedReader().use { it.readText() }
        }

        private const val TIMEOUT = 5_000L
        private const val TURN_TIMEOUT = 10_000L
        private val TITLES = listOf("Slow Desert", "Undertow", "Quiet Hours", "Harbour Lights", "Glass Coast", "Low Tide", "Paper Moon", "Last Train")

        private fun song(id: String, title: String) = CatalogSong(
            ref = ProviderRef(ProviderId("scripted"), id),
            title = title,
            artists = listOf(ArtistCredit("Idris")),
            album = null,
            duration = 4.minutes,
            artwork = null,
        )
    }
}
