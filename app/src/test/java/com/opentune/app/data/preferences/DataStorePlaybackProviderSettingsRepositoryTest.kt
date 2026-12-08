package com.opentune.app.data.preferences

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStorePlaybackProviderSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val alpha = ProviderId("alpha")

    @Test
    fun `saved playback settings are read back`() = runTest {
        val playback = DataStorePlaybackProviderSettingsRepository(store(file("playback")))

        playback.save(alpha, ProviderSetting(enabled = false, priority = 4))

        assertEquals(mapOf(alpha to ProviderSetting(false, 4)), playback.settings.first())
    }

    @Test
    fun `playback and catalogue settings do not affect each other`() = runTest {
        val catalogue = DataStoreProviderSettingsRepository(store(file("catalogue")))
        val playback = DataStorePlaybackProviderSettingsRepository(store(file("playback")))

        catalogue.save(alpha, ProviderSetting(enabled = false, priority = 1))
        assertTrue(playback.settings.first().isEmpty())

        playback.save(alpha, ProviderSetting(enabled = true, priority = 9))
        assertEquals(mapOf(alpha to ProviderSetting(false, 1)), catalogue.settings.first())
        assertEquals(mapOf(alpha to ProviderSetting(true, 9)), playback.settings.first())
    }

    private fun TestScope.store(file: File) = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }

    private fun file(name: String) = File(tmp.root, "$name-${System.nanoTime()}.preferences_pb")
}
