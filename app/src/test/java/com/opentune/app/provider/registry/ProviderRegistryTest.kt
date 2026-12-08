package com.opentune.app.provider.registry

import app.cash.turbine.test
import com.opentune.app.domain.model.CatalogCapability
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.SearchSuggestionsCapability
import com.opentune.app.provider.api.capabilities
import com.opentune.app.testing.FakeCatalogProvider
import com.opentune.app.testing.FakeSuggestingCatalogProvider
import com.opentune.app.testing.InMemoryProviderSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderRegistryTest {

    private val alpha = FakeCatalogProvider("alpha")
    private val beta = FakeSuggestingCatalogProvider("beta")
    private val gamma = FakeCatalogProvider("gamma")

    @Test
    fun `providers without settings are enabled and ordered by id`() = runTest {
        val registry = registry(gamma, alpha, beta)

        assertEquals(listOf("alpha", "beta", "gamma"), registry.enabledProviders().ids())
    }

    @Test
    fun `lower priority value comes first`() = runTest {
        val registry = registry(alpha, beta, gamma)

        registry.setPriority(ProviderId("gamma"), 1)

        assertEquals(listOf("gamma", "alpha", "beta"), registry.enabledProviders().ids())
    }

    @Test
    fun `disabled providers are excluded but still listed`() = runTest {
        val registry = registry(alpha, beta)

        registry.setEnabled(ProviderId("alpha"), false)

        assertEquals(listOf("beta"), registry.enabledProviders().ids())
        val listed = registry.providers.first()
        assertEquals(listOf("alpha", "beta"), listed.map { it.info.id.value })
        assertEquals(false, listed.first().setting.enabled)
    }

    @Test
    fun `saved settings are respected`() = runTest {
        val settings = InMemoryProviderSettingsRepository(
            mapOf(ProviderId("beta") to ProviderSetting(enabled = false, priority = 0)),
        )
        val registry = ProviderRegistry(setOf(alpha, beta), settings)

        assertEquals(listOf("alpha"), registry.enabledProviders().ids())
    }

    @Test
    fun `capability lookup returns only providers implementing it`() = runTest {
        val registry = registry(alpha, beta)

        val suggesting = registry.enabledProvidersWith<SearchSuggestionsCapability>()

        assertEquals(listOf(beta), suggesting)
    }

    @Test
    fun `capabilities are derived from implemented interfaces`() {
        assertEquals(setOf(CatalogCapability.SEARCH), alpha.capabilities)
        assertEquals(
            setOf(CatalogCapability.SEARCH, CatalogCapability.SEARCH_SUGGESTIONS),
            beta.capabilities,
        )
    }

    @Test
    fun `duplicate provider ids are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            registry(FakeCatalogProvider("alpha"), FakeCatalogProvider("alpha"))
        }
    }

    @Test
    fun `changing settings of an unknown provider fails`() = runTest {
        val registry = registry(alpha)

        val error = runCatching { registry.setEnabled(ProviderId("missing"), false) }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun `health starts unknown and follows refresh and reports`() = runTest {
        gamma.health = ProviderHealth.Degraded("slow")
        val throwing = object : FakeCatalogProvider("broken") {
            override suspend fun checkHealth(): ProviderHealth = error("boom")
        }
        val registry = registry(alpha, gamma, throwing)

        registry.providers.test {
            assertTrue(awaitItem().all { it.health == ProviderHealth.Unknown })

            registry.refreshHealth()
            val refreshed = expectMostRecentItem().associate { it.info.id.value to it.health }
            assertEquals(ProviderHealth.Available, refreshed["alpha"])
            assertEquals(ProviderHealth.Degraded("slow"), refreshed["gamma"])
            assertTrue(refreshed["broken"] is ProviderHealth.Unavailable)

            registry.reportHealth(ProviderId("alpha"), ProviderHealth.Unavailable("timeout"))
            val reported = awaitItem().first { it.info.id.value == "alpha" }
            assertEquals(ProviderHealth.Unavailable("timeout"), reported.health)
        }
    }

    private fun registry(vararg providers: CatalogProvider) =
        ProviderRegistry(providers.toSet(), InMemoryProviderSettingsRepository())

    private fun List<CatalogProvider>.ids() = map { it.id.value }
}
