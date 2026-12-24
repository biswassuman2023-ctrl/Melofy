package com.opentune.app.ui.feature.search

import android.app.SearchManager
import android.content.Intent
import android.provider.MediaStore
import androidx.annotation.StringRes
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.opentune.app.MainActivity
import com.opentune.app.R
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SearchType
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.CatalogSearchPage
import com.opentune.app.provider.api.CatalogSong
import com.opentune.app.testing.FakePlaybackController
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
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Search in the real app: the real view model, catalogue repository, registry and recent
 * searches, over a scripted source that never touches the network, and a player that plays nothing.
 */
@OptIn(ExperimentalTestApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class SearchInAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var source: ScriptedCatalog

    @Inject
    lateinit var player: FakePlaybackController

    @Before
    fun setUp() {
        hilt.inject()
        composeRule.onNode(isSearchTab(string(R.string.destination_search))).performClick()
    }

    @Test
    fun aSongFoundCanBePlayedAndQueued() {
        search("night")
        composeRule.waitUntilExactlyOneExists(hasText("Night Bus Home"), TIMEOUT)
        assertEquals(listOf("night"), source.searches)

        composeRule.onNodeWithText("Night Bus Home").performClick()
        composeRule.onNodeWithContentDescription(string(R.string.search_more_for, "Hollow")).performClick()
        composeRule.onNodeWithText(string(R.string.song_menu_add_to_queue)).performClick()

        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.message_added_to_queue, "Hollow")), TIMEOUT)
        composeRule.waitForIdle()
        val commands = synchronized(player.commands) { player.commands.toList() }
        assertEquals(2, commands.size)
        assertTrue(commands[0], commands[0].startsWith("playNow "))
        assertTrue(commands[1], commands[1].startsWith("addToQueue ["))
    }

    @Test
    fun whatIsSaidToThePhoneIsSearchedFor() {
        // Search opens with the keyboard, and the dock with its tabs makes way for it.
        Espresso.closeSoftKeyboard()
        composeRule.waitUntilExactlyOneExists(isTab(string(R.string.destination_home)), TIMEOUT)
        composeRule.onNode(isTab(string(R.string.destination_home))).performClick()
        val said = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .setPackage(composeRule.activity.packageName).putExtra(SearchManager.QUERY, " night ")
        composeRule.activity.startActivity(said)
        composeRule.waitUntilExactlyOneExists(hasText("Night Bus Home"), TIMEOUT)
        assertEquals(listOf("night"), source.searches)
    }

    @Test
    fun noConnectionIsSaidAndTryAgainSearchesAgain() {
        source.answer = { AppResult.Failure(AppError.Network) }
        search("night")
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.search_offline_title)), TIMEOUT)

        source.answer = { page() }
        composeRule.onNodeWithText(string(R.string.search_try_again)).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Night Bus Home"), TIMEOUT)
    }

    @Test
    fun aSearchBecomesARecentSearch() {
        search("night")
        composeRule.waitUntilExactlyOneExists(hasText("Night Bus Home"), TIMEOUT)
        composeRule.onNodeWithContentDescription(string(R.string.search_back)).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(string(R.string.search_recent)), TIMEOUT)
        composeRule.onNodeWithText("night").assertIsDisplayed()
    }

    private fun search(words: String) {
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInput(words)
        field.performImeAction()
    }

    private fun string(@StringRes id: Int, vararg args: Any): String = composeRule.activity.getString(id, *args)

    /** A source answering every search with [answer]. */
    @Singleton
    class ScriptedCatalog @Inject constructor() : CatalogProvider {
        override val id = ProviderId("scripted")
        override val displayName = "Scripted Music"
        val searches = mutableListOf<String>()

        @Volatile
        var answer: (String) -> AppResult<CatalogSearchPage> = { page() }

        override suspend fun checkHealth() = ProviderHealth.Available

        override suspend fun search(query: String, types: Set<SearchType>, limit: Int): AppResult<CatalogSearchPage> {
            synchronized(searches) { searches += query }
            return answer(query)
        }
    }

    @Module
    @InstallIn(SingletonComponent::class)
    object ScriptedCatalogModule {
        @Provides
        @IntoSet
        fun catalog(source: ScriptedCatalog): CatalogProvider = source
    }

    private companion object {
        const val TIMEOUT = 5_000L

        fun page() = AppResult.Success(
            CatalogSearchPage(
                songs = listOf(song("bus", "Night Bus Home", "Low Signal"), song("hollow", "Hollow", "Idris")),
            ),
        )

        fun song(id: String, title: String, artist: String) = CatalogSong(
            ref = ProviderRef(ProviderId("scripted"), id),
            title = title,
            artists = listOf(ArtistCredit(artist)),
            album = null,
            duration = 4.minutes,
            artwork = null,
        )
    }
}
