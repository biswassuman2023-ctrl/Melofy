package com.opentune.app.ui.feature.search

import android.graphics.Bitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.Artwork
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.provider.api.SearchSuggestionsCapability
import com.opentune.app.provider.registry.ProviderRegistry
import com.opentune.app.testing.FakePlaybackController
import com.opentune.app.testing.UiFixtures
import com.opentune.app.ui.glass.SpecimenCovers
import com.opentune.app.ui.glass.SpecimenSong
import com.opentune.app.ui.isSearchButton
import com.opentune.app.ui.isTab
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
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of Search in the real app, in each of its states and both themes, to the app's
 * `files/captures/`. The source is scripted: nothing is fetched. Skipped unless run with
 * `-e melofyCapture true`.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SearchCaptureTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject lateinit var source: CaptureCatalog
    @Inject lateinit var failing: FailingCatalog
    @Inject lateinit var player: FakePlaybackController
    @Inject lateinit var appearance: AppearanceRepository
    @Inject lateinit var registry: ProviderRegistry

    private val device = InstrumentationRegistry.getInstrumentation()
    private var theme = ""

    @Test
    fun captureSearch() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("melofyCapture") == "true")
        hilt.inject()
        val specimens = SpecimenCovers(device.targetContext).songs
        // Enough songs to scroll under the dock, the covers used again, each with its own length.
        val listed = specimens + MORE.mapIndexed { index, (title, artist) -> SpecimenSong(title, artist, specimens[index % specimens.size].cover) }
        source.songs = listed.mapIndexed { index, it -> song("$index", it.title, it.artist, it.cover, LENGTHS[index % LENGTHS.size]) }
        val queued = specimens.mapIndexed { index, it -> UiFixtures.entry("$index", it.title, it.artist, it.cover) }
        player.state.value = UiFixtures.playing(*queued.toTypedArray(), index = 1)
        runBlocking { registry.setEnabled(failing.id, false) }
        composeRule.onNode(isSearchButton(string(R.string.destination_search))).performClick()
        for (theme in listOf(ThemeChoice.DARK, ThemeChoice.LIGHT)) {
            runBlocking { appearance.update { it.copy(theme = theme) } }
            this.theme = theme.name.lowercase()
            captureEverything()
        }
        runBlocking { appearance.update { it.copy(theme = ThemeChoice.SYSTEM) } }
        Thread.sleep(SETTLE_MILLIS)
    }

    private fun captureEverything() {
        backToRecent()
        save("$theme-01-resting")

        field().performClick()
        Thread.sleep(SHORT_MILLIS)
        save("$theme-01b-keyboard")

        field().performTextInput("ni")
        composeRule.waitUntilAtLeastOneExists(hasText("night bus home"), TIMEOUT)
        save("$theme-02-typing")

        val waiting = CompletableDeferred<Unit>()
        source.waitFor = waiting
        search("night")
        composeRule.waitUntilAtLeastOneExists(hasContentDescription(string(R.string.search_loading)), TIMEOUT)
        save("$theme-03-loading")
        waiting.complete(Unit)
        composeRule.waitUntilAtLeastOneExists(hasText(source.songs[0].title), TIMEOUT)
        composeRule.waitUntilDoesNotExist(hasContentDescription(string(R.string.search_loading)), TIMEOUT)
        // The test's clock moves only when told; let the results be drawn before the picture.
        composeRule.mainClock.advanceTimeBy(SHORT_MILLIS)
        // ...and give the screen real time to show that frame (a stale loading frame was caught).
        Thread.sleep(SHORT_MILLIS)
        composeRule.mainClock.advanceTimeByFrame()
        save("$theme-04-results")
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(SCROLLED_TO)
        Thread.sleep(SHORT_MILLIS)
        save("$theme-04b-scrolled")
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)

        val more = string(R.string.search_more_for, source.songs[1].title)
        // In landscape the second song is below the first screen, and brought just into view it can
        // lie under the dock (the list scrolls beneath it): bring the "More songs" heading, which it
        // follows, to the top of the list instead.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToKey("more")
        composeRule.onNodeWithContentDescription(more).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(string(R.string.song_menu_add_to_queue)), TIMEOUT)
        save("$theme-05-menu")
        composeRule.onNodeWithText(string(R.string.song_menu_add_to_queue)).performClick()
        Thread.sleep(SHORT_MILLIS)
        save("$theme-06-added")
        // The test's clock moves only when told; the message would otherwise stay in every picture.
        composeRule.mainClock.advanceTimeBy(MESSAGE_MILLIS)

        runBlocking { registry.setEnabled(failing.id, true) }
        searchAnswered("night", "06b-some-missing") { page() }
        runBlocking { registry.setEnabled(failing.id, false) }

        searchAnswered("undertow", "07-no-match") { AppResult.Success(CatalogSearchPage()) }
        searchAnswered("glass", "08-offline") { AppResult.Failure(AppError.Network) }
        searchAnswered("harbour", "09-source-error") { AppResult.Failure(AppError.Unexpected("HTTP 400")) }

        runBlocking { registry.setEnabled(source.id, false) }
        searchAnswered("slow", "10-off") { page() }
        runBlocking { registry.setEnabled(source.id, true) }

        backToRecent()
        Thread.sleep(SHORT_MILLIS)
        save("$theme-11-recent")
        // In landscape the Clear chip is below the first screen.
        composeRule.onNode(hasScrollToIndexAction()).performScrollToKey("clearRecent")
        composeRule.onNodeWithText(string(R.string.search_clear_recent)).performClick()
        Thread.sleep(SHORT_MILLIS)
        save("$theme-12-confirm")
        composeRule.onNodeWithText(string(R.string.search_cancel)).performClick()
    }

    private fun searchAnswered(words: String, name: String, answer: (String) -> AppResult<CatalogSearchPage>) {
        source.answer = answer
        search(words)
        Thread.sleep(SHORT_MILLIS)
        save("$theme-$name")
        source.answer = { page() }
    }

    private fun search(words: String) {
        field().performTextClearance()
        field().performTextInput(words)
        field().performImeAction()
    }

    private fun backToRecent() {
        composeRule.waitForIdle()
        val back = composeRule.onAllNodes(hasContentDescription(string(R.string.search_back))).fetchSemanticsNodes()
        if (back.isNotEmpty()) composeRule.onNodeWithContentDescription(string(R.string.search_back)).performClick()
        composeRule.waitForIdle()
    }

    private fun field() = composeRule.onNode(hasSetTextAction())

    private fun save(name: String) {
        composeRule.waitForIdle()
        val image = generateSequence { Thread.sleep(SETTLE_MILLIS); 0 }.take(TRIES)
            .firstNotNullOf { device.uiAutomation.takeScreenshot() }
        val folder = File(device.targetContext.filesDir, "captures").apply { mkdirs() }
        File(folder, "search-$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun string(id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    private fun page() = AppResult.Success(CatalogSearchPage(songs = source.songs))

    /** The songs of the specimen covers, with suggestions; [waitFor] holds a search back. */
    @Singleton
    class CaptureCatalog @Inject constructor() : CatalogProvider, SearchSuggestionsCapability {
        override val id = ProviderId("capture")
        override val displayName = "YouTube Music"

        @Volatile var songs: List<CatalogSong> = emptyList()

        @Volatile var answer: (String) -> AppResult<CatalogSearchPage> = { AppResult.Success(CatalogSearchPage(songs = songs)) }

        @Volatile var waitFor: CompletableDeferred<Unit>? = null

        override suspend fun checkHealth() = ProviderHealth.Available

        override suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage> {
            waitFor?.await()
            waitFor = null
            return answer(query)
        }

        override suspend fun searchSuggestions(query: String) =
            AppResult.Success(listOf("night bus home", "night bus home live", "nightfall", "night drive"))
    }

    /** A second source, turned on only to show what a failing one looks like beside a working one. */
    @Singleton
    class FailingCatalog @Inject constructor() : CatalogProvider {
        override val id = ProviderId("failing")
        override val displayName = "Other Music"

        override suspend fun checkHealth() = ProviderHealth.Available

        override suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage> =
            AppResult.Failure(AppError.Network)
    }

    @Module
    @InstallIn(SingletonComponent::class)
    object CaptureCatalogModule {
        @Provides
        @IntoSet
        fun catalog(source: CaptureCatalog): CatalogProvider = source

        @Provides
        @IntoSet
        fun failing(source: FailingCatalog): CatalogProvider = source
    }

    private companion object {
        const val TIMEOUT = 10_000L
        const val SETTLE_MILLIS = 1_500L
        const val SHORT_MILLIS = 1_000L
        const val TRIES = 5
        const val MESSAGE_MILLIS = 12_000L
        const val SCROLLED_TO = 7

        /** Invented songs for the longer list; one has a long name, to see how rows cut it. */
        val MORE = listOf(
            "Paper Lanterns" to "Maren Vale",
            "Glasshouse" to "Mere",
            "Coastline, Late" to "Harbour Lights",
            "Nocturne for the Last Train (Live at the Old Exchange, 2019)" to "The Quiet Assembly",
            "Hollow" to "Idris",
            "Amber Static" to "Low Signal",
            "Weightless Room" to "Anna Wren",
        )
        val LENGTHS = listOf(222, 247, 189, 301, 176, 264, 3_765, 208, 233, 195, 412, 158, 241).map { it.seconds }

        fun song(id: String, title: String, artist: String, cover: String?, length: Duration) = CatalogSong(
            ref = ProviderRef(ProviderId("capture"), id),
            title = title,
            artists = listOf(ArtistCredit(artist)),
            album = null,
            duration = length,
            artwork = cover?.let(::Artwork),
        )
    }
}
