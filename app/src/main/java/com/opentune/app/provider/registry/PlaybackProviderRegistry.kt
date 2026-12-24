package com.opentune.app.provider.registry

import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderSetting
import com.opentune.app.domain.repository.PlaybackProviderSettingsRepository
import com.opentune.app.provider.api.LosslessPlaybackCapability
import com.opentune.app.provider.api.OfflineCapability
import com.opentune.app.provider.api.PlaybackProvider
import com.opentune.app.provider.api.isConnected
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

/** A registered playback provider together with its playback setting and last known health. */
data class RegisteredPlaybackProvider(
    val id: ProviderId,
    val displayName: String,
    val setting: ProviderSetting,
    val health: ProviderHealth,
    /** Whether it really has lossless songs. */
    val lossless: Boolean = false,
    /** Whether it may give songs to keep. */
    val offline: Boolean = false,
)

/**
 * Single place that knows which playback providers exist, which are enabled for playback, in
 * what order they are tried and how healthy they are. Works like the catalogue
 * [ProviderRegistry] but with its own settings ([PlaybackProviderSettingsRepository]) and health,
 * so playback and catalogue configuration never affect each other.
 *
 * Providers are contributed through Hilt multibinding; adding or removing one never changes the
 * resolver or the player.
 */
@Singleton
class PlaybackProviderRegistry @Inject constructor(
    providers: Set<@JvmSuppressWildcards PlaybackProvider>,
    private val settingsRepository: PlaybackProviderSettingsRepository,
) {
    private val providersById: Map<ProviderId, PlaybackProvider> = providers.associateBy { it.id }
    private val health = MutableStateFlow<Map<ProviderId, ProviderHealth>>(emptyMap())

    init {
        require(providersById.size == providers.size) {
            "Duplicate playback provider ids: ${providers.groupBy { it.id }.filterValues { it.size > 1 }.keys}"
        }
    }

    /** Every registered playback provider with settings and health, in priority order. */
    val providers: Flow<List<RegisteredPlaybackProvider>> =
        combine(settingsRepository.settings, health, providersById.values.missingSignIn()) { saved, healthById, missing ->
            providersById.values.filter { it !in missing }.inPriorityOrder(saved) { it.id }.map { provider ->
                RegisteredPlaybackProvider(
                    id = provider.id,
                    displayName = provider.displayName,
                    setting = saved.settingFor(provider.id),
                    health = healthById[provider.id] ?: ProviderHealth.Unknown,
                    lossless = provider is LosslessPlaybackCapability,
                    offline = provider is OfflineCapability,
                )
            }
        }

    /** Providers enabled for playback, in priority order, as currently saved. */
    suspend fun enabledProviders(): List<PlaybackProvider> {
        val saved = settingsRepository.settings.first()
        return providersById.values
            .inPriorityOrder(saved) { it.id }
            .filter { saved.settingFor(it.id).enabled && it.isConnected() }
    }

    fun nameOf(id: ProviderId): String = providersById[id]?.displayName ?: id.value

    suspend fun setEnabled(id: ProviderId, enabled: Boolean) = updateSetting(id) { it.copy(enabled = enabled) }

    suspend fun setPriority(id: ProviderId, priority: Int) = updateSetting(id) { it.copy(priority = priority) }

    /** Records health observed elsewhere, e.g. by the resolver after a request. */
    fun reportHealth(id: ProviderId, providerHealth: ProviderHealth) {
        requireKnown(id)
        health.update { it + (id to providerHealth) }
    }

    /** Asks every registered playback provider for its health, in parallel. */
    suspend fun refreshHealth() = coroutineScope {
        providersById.values
            .map { provider -> async { provider.id to safeHealth { provider.checkHealth() } } }
            .awaitAll()
            .forEach { (id, providerHealth) -> reportHealth(id, providerHealth) }
    }

    private suspend fun updateSetting(id: ProviderId, change: (ProviderSetting) -> ProviderSetting) {
        requireKnown(id)
        val current = settingsRepository.settings.first().settingFor(id)
        settingsRepository.save(id, change(current))
    }

    private fun requireKnown(id: ProviderId) {
        require(id in providersById) { "Unknown playback provider: $id" }
    }
}
