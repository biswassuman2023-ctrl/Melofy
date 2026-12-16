package com.opentune.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.opentune.app.domain.model.FavouritesSort
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreLibrarySettingsTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `plays are remembered until the user says otherwise, and the choice lasts`() = runTest {
        val file = File(folder.root, "history.preferences_pb")
        opened(file) { store ->
            val setting = DataStoreHistorySettingRepository(store)
            assertEquals(true, setting.rememberPlays.first())
            setting.setRememberPlays(false)
        }
        opened(file) { assertEquals(false, DataStoreHistorySettingRepository(it).rememberPlays.first()) }
    }

    @Test
    fun `a setting that can't be read records nothing`() = runTest {
        assertEquals(false, DataStoreHistorySettingRepository(Broken).rememberPlays.first())
        assertEquals(FavouritesSort.RECENTLY_ADDED, DataStoreLibraryViewRepository(Broken).favouritesSort.first())
    }

    @Test
    fun `the favourites' order lasts`() = runTest {
        val file = File(folder.root, "view.preferences_pb")
        opened(file) { store ->
            val view = DataStoreLibraryViewRepository(store)
            assertEquals(FavouritesSort.RECENTLY_ADDED, view.favouritesSort.first())
            view.setFavouritesSort(FavouritesSort.MOST_PLAYED)
        }
        opened(file) { assertEquals(FavouritesSort.MOST_PLAYED, DataStoreLibraryViewRepository(it).favouritesSort.first()) }
    }

    /** DataStore allows one open store per file, so each is closed before the next. */
    private suspend fun TestScope.opened(file: File, use: suspend (DataStore<Preferences>) -> Unit) {
        val job = Job()
        use(PreferenceDataStoreFactory.create(scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + job)) { file })
        job.cancelAndJoin()
    }

    private object Broken : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("broken") }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = throw IOException("broken")
    }
}
