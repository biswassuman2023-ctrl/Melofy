package com.opentune.app.provider.registry

import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.provider.api.LosslessPlaybackCapability
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.testing.FakeCatalogProvider
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistryMusicSourcesTest {

    private val catalogueSettings = InMemoryProviderSettingsRepository()
    private val playbackSettings = InMemoryPlaybackProviderSettingsRepository()
    private val alpha = FakeCatalogProvider("alpha", displayName = "Alpha Music")
    private val alphaPlays = FakePlaybackProvider("alpha", displayName = "Alpha Music")
    private val searchOnly = FakeCatalogProvider("beta")
    private val catalogue = ProviderRegistry(setOf(alpha, searchOnly), catalogueSettings)
    private val playback = PlaybackProviderRegistry(setOf(alphaPlays), playbackSettings)
    private val sources = RegistryMusicSources(catalogue, playback)

    @Test
    fun `each source shows its search and playing uses, both on and unchecked by default`() = runTest {
        val all = sources.sources.first()
        val alphaSource = all.single { it.id == ProviderId("alpha") }
        assertEquals("Alpha Music", alphaSource.name)
        assertEquals(SourceUse(true, ProviderHealth.Unknown), alphaSource.search)
        assertEquals(SourceUse(true, ProviderHealth.Unknown), alphaSource.playing)
        assertNull(all.single { it.id == ProviderId("beta") }.playing)
    }

    @Test
    fun `a source has lossless only if its provider says it really does`() = runTest {
        assertEquals(false, sources.sources.first().single { it.id == ProviderId("alpha") }.lossless)
        val provider = object : PlaybackProvider by alphaPlays, LosslessPlaybackCapability {}
        val real = RegistryMusicSources(catalogue, PlaybackProviderRegistry(setOf(provider), playbackSettings))
        assertEquals(true, real.sources.first().single { it.id == ProviderId("alpha") }.lossless)
    }

    @Test
    fun `turning search off touches only the catalogue setting`() = runTest {
        sources.setUsedForSearch(ProviderId("alpha"), false)
        assertEquals(false, catalogueSettings.settings.first()[ProviderId("alpha")]?.enabled)
        assertNull(playbackSettings.settings.first()[ProviderId("alpha")])
        val alphaSource = sources.sources.first().single { it.id == ProviderId("alpha") }
        assertEquals(false, alphaSource.search?.enabled)
        assertEquals(true, alphaSource.playing?.enabled)
    }

    @Test
    fun `turning playing off touches only the playback setting`() = runTest {
        sources.setUsedForPlaying(ProviderId("alpha"), false)
        assertEquals(ProviderSetting(enabled = false, priority = 100), playbackSettings.settings.first()[ProviderId("alpha")])
        assertNull(catalogueSettings.settings.first()[ProviderId("alpha")])
    }

    @Test
    fun `health reported by the registries is shown, and reading sources contacts no provider`() = runTest {
        catalogue.reportHealth(ProviderId("alpha"), ProviderHealth.Available)
        playback.reportHealth(ProviderId("alpha"), ProviderHealth.Degraded("slow"))
        val alphaSource = sources.sources.first().single { it.id == ProviderId("alpha") }
        assertEquals(ProviderHealth.Available, alphaSource.search?.health)
        assertTrue(alphaSource.playing?.health is ProviderHealth.Degraded)
        assertTrue(alpha.searchCalls.isEmpty())
        assertTrue(alphaPlays.resolveCalls.isEmpty())
    }
}
