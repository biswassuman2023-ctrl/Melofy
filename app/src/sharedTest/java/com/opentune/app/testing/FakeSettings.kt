package com.opentune.app.testing

import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.MusicSourcesRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The look, kept in memory; [failing] makes every write throw, as a broken file would. */
class InMemoryAppearance(initial: Appearance = Appearance()) : AppearanceRepository {
    override val appearance = MutableStateFlow(initial)
    var failing = false

    override suspend fun update(change: (Appearance) -> Appearance) {
        if (failing) throw java.io.IOException("can't write")
        appearance.update(change)
    }
}

/** How songs should sound, kept in memory. */
class InMemoryPlaybackSettings(initial: PlaybackSettings = PlaybackSettings()) : PlaybackSettingsRepository {
    override val settings = MutableStateFlow(initial)

    override suspend fun update(change: (PlaybackSettings) -> PlaybackSettings) = settings.update(change)
}

/** Music sources in memory, with the switches remembered as the registries would remember them. */
class InMemoryMusicSources(vararg initial: MusicSource) : MusicSourcesRepository {
    override val sources = MutableStateFlow(initial.toList())

    override suspend fun setUsedForSearch(id: ProviderId, enabled: Boolean) =
        change(id) { it.copy(search = it.search?.copy(enabled = enabled)) }

    override suspend fun setUsedForPlaying(id: ProviderId, enabled: Boolean) =
        change(id) { it.copy(playing = it.playing?.copy(enabled = enabled)) }

    private fun change(id: ProviderId, edit: (MusicSource) -> MusicSource) =
        sources.update { all -> all.map { if (it.id == id) edit(it) else it } }

    companion object {
        /** YouTube Music as Melofy registers it: both uses, on, health as given. */
        fun youTube(search: ProviderHealth = ProviderHealth.Unknown, playing: ProviderHealth = ProviderHealth.Unknown) =
            MusicSource(ProviderId("youtube"), "YouTube Music", SourceUse(true, search), SourceUse(true, playing))
    }
}
