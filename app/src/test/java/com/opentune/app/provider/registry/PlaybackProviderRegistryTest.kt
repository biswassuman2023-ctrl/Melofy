package com.opentune.app.provider.registry

import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.testing.FakeCatalogProvider
import com.opentune.app.testing.FakePlaybackProvider
import com.opentune.app.testing.InMemoryPlaybackProviderSettingsRepository
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackProviderRegistryTest {

    private val alpha = FakePlaybackProvider("alpha")
    private val beta = FakePlaybackProvider("beta")
    private val gamma = FakePlaybackProvider("gamma")

    @Test
    fun `no providers means nothing is enabled`() = runTest {
        assertTrue(registry().enabledProviders().isEmpty())
        assertTrue(registry().providers.first().isEmpty())
    }

    @Test
    fun `providers without settings are enabled and ordered by id`() = runTest {
        assertEquals(listOf("alpha", "beta", "gamma"), registry(gamma, alpha, beta).enabledProviders().ids())
    }

    @Test
    fun `lower priority value comes first`() = runTest {
        val registry = registry(alpha, beta, gamma)

        registry.setPriority(ProviderId("gamma"), 1)

        assertEquals(listOf("gamma", "alpha", "beta"), registry.enabledProviders().ids())
    }

    @Test
    fun `disabled providers are left out but still listed`() = runTest {
        val registry = registry(alpha, beta)

        registry.setEnabled(ProviderId("alpha"), false)

        assertEquals(listOf("beta"), registry.enabledProviders().ids())
        val listed = registry.providers.first()
        assertEquals(listOf("alpha", "beta"), listed.map { it.id.value })
        assertEquals(ProviderSetting(enabled = false, priority = 100), listed.first().setting)
    }

    @Test
    fun `setting one value keeps the other`() = runTest {
        val registry = registry(alpha)

        registry.setPriority(ProviderId("alpha"), 7)
        registry.setEnabled(ProviderId("alpha"), false)

        assertEquals(ProviderSetting(enabled = false, priority = 7), registry.providers.first().single().setting)
    }

    @Test
    fun `playback settings are independent of catalogue settings for the same provider id`() = runTest {
        val catalogueSettings = InMemoryProviderSettingsRepository()
        val catalogue = ProviderRegistry(setOf(FakeCatalogProvider("alpha")), catalogueSettings)
        val playbackSettings = InMemoryPlaybackProviderSettingsRepository()
        val playback = PlaybackProviderRegistry(setOf(alpha), playbackSettings)

        catalogue.setEnabled(ProviderId("alpha"), false)
        assertEquals(listOf("alpha"), playback.enabledProviders().ids())

        playback.setPriority(ProviderId("alpha"), 3)
        assertEquals(
            mapOf(ProviderId("alpha") to ProviderSetting(enabled = false, priority = 100)),
            catalogueSettings.settings.first(),
        )
        assertEquals(
            mapOf(ProviderId("alpha") to ProviderSetting(enabled = true, priority = 3)),
            playbackSettings.settings.first(),
        )
    }

    @Test
    fun `duplicate provider ids are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            registry(FakePlaybackProvider("alpha"), FakePlaybackProvider("alpha"))
        }
    }

    @Test
    fun `unknown provider ids are rejected`() = runTest {
        val registry = registry(alpha)

        assertThrows(IllegalArgumentException::class.java) { registry.reportHealth(ProviderId("zeta"), ProviderHealth.Available) }
        val failure = runCatching { registry.setEnabled(ProviderId("zeta"), false) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun `reported health is listed and starts unknown`() = runTest {
        val registry = registry(alpha, beta)

        registry.reportHealth(ProviderId("beta"), ProviderHealth.Degraded("slow"))

        assertEquals(
            listOf(ProviderHealth.Unknown, ProviderHealth.Degraded("slow")),
            registry.providers.first().map { it.health },
        )
    }

    @Test
    fun `refreshing health asks every provider and marks a throwing one unavailable`() = runTest {
        beta.health = ProviderHealth.Degraded("busy")
        gamma.healthThrows = IllegalStateException("boom")
        val registry = registry(alpha, beta, gamma)

        registry.refreshHealth()

        val health = registry.providers.first().associate { it.id.value to it.health }
        assertEquals(ProviderHealth.Available, health["alpha"])
        assertEquals(ProviderHealth.Degraded("busy"), health["beta"])
        assertTrue(health["gamma"] is ProviderHealth.Unavailable)
    }

    private fun registry(vararg providers: PlaybackProvider) =
        PlaybackProviderRegistry(providers.toSet(), InMemoryPlaybackProviderSettingsRepository())

    private fun List<PlaybackProvider>.ids() = map { it.id.value }
}
