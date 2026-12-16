package com.opentune.app.provider.registry

import com.opentune.app.domain.model.LyricsSource
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.repository.LyricsProviderSettingsRepository
import com.opentune.app.domain.repository.LyricsSourcesRepository
import com.opentune.app.provider.api.LyricsProvider
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/**
 * Which lyrics sources exist, which are switched on, in what order they are asked and how they
 * last behaved. Works like the playback registry, with its own settings. Sources with the same
 * saved priority are asked by their [LyricsProvider.rank].
 */
@Singleton
class LyricsProviderRegistry @Inject constructor(
    providers: Set<@JvmSuppressWildcards LyricsProvider>,
    private val settings: LyricsProviderSettingsRepository,
) : LyricsSourcesRepository {
    private val ranked = providers.sortedWith(compareBy({ it.rank }, { it.id.value }))
    private val health = MutableStateFlow<Map<ProviderId, ProviderHealth>>(emptyMap())

    init {
        require(ranked.distinctBy { it.id }.size == ranked.size) { "Duplicate lyrics provider ids" }
    }

    override val sources: Flow<List<LyricsSource>> = combine(settings.settings, health) { saved, healthById ->
        ranked.sortedBy { saved.settingFor(it.id).priority }.map {
            LyricsSource(it.id, it.displayName, SourceUse(saved.settingFor(it.id).enabled, healthById[it.id] ?: ProviderHealth.Unknown))
        }
    }

    /** The sources switched on, in the order to ask them. */
    suspend fun enabledProviders(): List<LyricsProvider> {
        val saved = settings.settings.first()
        return ranked.filter { saved.settingFor(it.id).enabled }.sortedBy { saved.settingFor(it.id).priority }
    }

    override suspend fun setEnabled(id: ProviderId, enabled: Boolean) {
        requireKnown(id)
        settings.save(id, settings.settings.first().settingFor(id).copy(enabled = enabled))
    }

    fun reportHealth(id: ProviderId, providerHealth: ProviderHealth) {
        requireKnown(id)
        health.update { it + (id to providerHealth) }
    }

    private fun requireKnown(id: ProviderId) = require(ranked.any { it.id == id }) { "Unknown lyrics provider: $id" }
}
