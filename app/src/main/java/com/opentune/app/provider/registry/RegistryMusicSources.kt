package com.opentune.app.provider.registry

import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.repository.MusicSourcesRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * The two registries seen as one list of sources, for Settings. It only reads them and changes
 * their saved switches: no provider is asked anything, and nothing about how they work changes.
 */
class RegistryMusicSources @Inject constructor(
    private val catalogue: ProviderRegistry,
    private val playback: PlaybackProviderRegistry,
) : MusicSourcesRepository {

    override val sources: Flow<List<MusicSource>> =
        combine(catalogue.providers, playback.providers) { searching, playing ->
            val ids = (searching.map { it.info.id } + playing.map { it.id }).distinct()
            ids.map { id ->
                val search = searching.firstOrNull { it.info.id == id }
                val play = playing.firstOrNull { it.id == id }
                MusicSource(
                    id = id,
                    name = search?.info?.displayName ?: play?.displayName ?: id.value,
                    search = search?.let { SourceUse(it.setting.enabled, it.health) },
                    playing = play?.let { SourceUse(it.setting.enabled, it.health) },
                    lossless = play?.lossless == true,
                )
            }
        }

    override suspend fun setUsedForSearch(id: ProviderId, enabled: Boolean) = catalogue.setEnabled(id, enabled)

    override suspend fun setUsedForPlaying(id: ProviderId, enabled: Boolean) = playback.setEnabled(id, enabled)
}
