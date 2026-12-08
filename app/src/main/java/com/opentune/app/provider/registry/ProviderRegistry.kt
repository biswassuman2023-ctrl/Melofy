package com.opentune.app.provider.registry

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderInfo
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.repository.ProviderSettingsRepository
import com.opentune.app.provider.api.CatalogProvider
import com.opentune.app.provider.api.info
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** A registered provider together with the user's setting and its last known health. */
data class RegisteredProvider(
    val info: ProviderInfo,
    val setting: ProviderSetting,
    val health: ProviderHealth,
)

/**
 * Single place that knows which catalogue providers exist, which are enabled, in what order
 * they are used, what they support and how healthy they are.
 *
 * Providers are contributed through Hilt multibinding; settings are persisted through
 * [ProviderSettingsRepository]; health is kept in memory and refreshed on demand.
 */
@Singleton
class ProviderRegistry @Inject constructor(
    providers: Set<@JvmSuppressWildcards CatalogProvider>,
    private val settingsRepository: ProviderSettingsRepository,
) {
    private val providersById: Map<ProviderId, CatalogProvider> = providers.associateBy { it.id }
    private val health = MutableStateFlow<Map<ProviderId, ProviderHealth>>(emptyMap())

    init {
        require(providersById.size == providers.size) {
            "Duplicate provider ids: ${providers.groupBy { it.id }.filterValues { it.size > 1 }.keys}"
        }
    }

    /** Every registered provider with settings and health, in priority order. */
    val providers: Flow<List<RegisteredProvider>> =
        combine(settingsRepository.settings, health) { saved, healthById ->
            ordered(saved).map { provider ->
                RegisteredProvider(
                    info = provider.info,
                    setting = saved.settingFor(provider.id),
                    health = healthById[provider.id] ?: ProviderHealth.Unknown,
                )
            }
        }

    /** Enabled providers in priority order, as currently saved. */
    suspend fun enabledProviders(): List<CatalogProvider> {
        val saved = settingsRepository.settings.first()
        return ordered(saved).filter { saved.settingFor(it.id).enabled }
    }

    /** Enabled providers that implement capability [T], in priority order. */
    suspend inline fun <reified T : Any> enabledProvidersWith(): List<T> =
        enabledProviders().filterIsInstance<T>()

    suspend fun setEnabled(id: ProviderId, enabled: Boolean) = updateSetting(id) { it.copy(enabled = enabled) }

    suspend fun setPriority(id: ProviderId, priority: Int) = updateSetting(id) { it.copy(priority = priority) }

    /** Records health observed elsewhere, e.g. by the catalogue repository after a request. */
    fun reportHealth(id: ProviderId, providerHealth: ProviderHealth) {
        requireKnown(id)
        health.update { it + (id to providerHealth) }
    }

    /** Asks every registered provider for its health, in parallel. */
    suspend fun refreshHealth() = coroutineScope {
        providersById.values
            .map { provider -> async { provider.id to provider.safeHealth() } }
            .awaitAll()
            .forEach { (id, providerHealth) -> reportHealth(id, providerHealth) }
    }

    private suspend fun updateSetting(id: ProviderId, change: (ProviderSetting) -> ProviderSetting) {
        requireKnown(id)
        val current = settingsRepository.settings.first().settingFor(id)
        settingsRepository.save(id, change(current))
    }

    private fun ordered(saved: Map<ProviderId, ProviderSetting>): List<CatalogProvider> =
        providersById.values.sortedWith(
            compareBy<CatalogProvider> { saved.settingFor(it.id).priority }.thenBy { it.id.value },
        )

    private fun requireKnown(id: ProviderId) {
        require(id in providersById) { "Unknown provider: $id" }
    }

    private suspend fun CatalogProvider.safeHealth(): ProviderHealth =
        when (val result = appResultOf { checkHealth() }) {
            is AppResult.Success -> result.value
            is AppResult.Failure -> ProviderHealth.Unavailable(result.error.toString())
        }

    private fun Map<ProviderId, ProviderSetting>.settingFor(id: ProviderId): ProviderSetting =
        this[id] ?: DEFAULT_SETTING

    companion object {
        /** Registered providers are enabled by default; ties in priority are ordered by id. */
        val DEFAULT_SETTING = ProviderSetting(enabled = true, priority = 100)
    }
}
