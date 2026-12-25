package com.opentune.app.ui.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.AppIcon
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SettingsColour
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppIconRepository
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.LyricsRepository
import com.opentune.app.domain.repository.LyricsSettingRepository
import com.opentune.app.domain.repository.LyricsSourcesRepository
import com.opentune.app.domain.repository.MusicServerRepository
import com.opentune.app.domain.repository.MusicSourcesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.domain.repository.SearchHistoryRepository
import com.opentune.app.domain.repository.SearchedSongsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Settings. Every switch writes the saved choice and the screen shows what was saved, so a switch
 * that couldn't be saved goes back by itself. Nothing here contacts a music or lyrics source.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appearance: AppearanceRepository,
    private val sources: MusicSourcesRepository,
    private val history: SearchHistoryRepository,
    private val historySetting: HistorySettingRepository,
    private val plays: PlayHistoryRepository,
    private val showLyrics: LyricsSettingRepository,
    private val lyricsSources: LyricsSourcesRepository,
    private val lyrics: LyricsRepository,
    servers: MusicServerRepository,
    downloads: DownloadsRepository,
    playback: PlaybackSettingsRepository,
    private val icons: AppIconRepository,
    private val searched: SearchedSongsRepository,
) : ViewModel() {

    private val ownSettings =
        combine(
            combine(appearance.appearance, icons.icon, ::Pair),
            sources.sources,
            // Songs whose words were forgotten one by one can still be cleared.
            combine(history.recentSearches, searched.songs) { words, songs -> if (words.isEmpty()) songs.size else words.size },
            historySetting.rememberPlays,
            plays.recentlyPlayed().map { it.getOrNull()?.size },
        ) { (look, icon), sources, searches, remember, played -> SettingsUiState(look, sources, searches, remember, played, appIcon = icon) }

    val ui: StateFlow<SettingsUiState> =
        combine(
            ownSettings,
            combine(showLyrics.showLyrics, lyricsSources.sources, lyrics.savedSongs, ::LyricsSettings),
            servers.server,
            downloads.available,
            playback.settings,
        ) { own, words, server, canDownload, sound ->
            own.copy(lyrics = words, server = server, downloads = canDownload, wifiQuality = sound.wifiQuality)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), SettingsUiState())

    fun setTheme(theme: ThemeChoice) = save { appearance.update { it.copy(theme = theme) } }

    fun setSettingsColour(colour: SettingsColour) = save { appearance.update { it.copy(settingsColour = colour) } }

    fun setAppIcon(icon: AppIcon) = icons.choose(icon)

    fun setSolidPanels(on: Boolean) = save { appearance.update { it.copy(solidPanels = on) } }

    fun setLessMotion(on: Boolean) = save { appearance.update { it.copy(lessMotion = on) } }

    fun setUsedForSearch(id: ProviderId, on: Boolean) = save { sources.setUsedForSearch(id, on) }

    fun setUsedForPlaying(id: ProviderId, on: Boolean) = save { sources.setUsedForPlaying(id, on) }

    /** The screen has asked first. */
    fun clearRecentSearches() = save {
        history.clear()
        searched.clear()
    }

    /** Off stops remembering; what is already there stays until it is cleared. */
    fun setRememberPlays(on: Boolean) = save { historySetting.setRememberPlays(on) }

    /** The screen has asked first. */
    fun clearRecentlyPlayed() = save { plays.clear() }

    /** Off asks no source and shows no words; saved ones stay until they are cleared. */
    fun setShowLyrics(on: Boolean) = save { showLyrics.setShowLyrics(on) }

    fun setLyricsSource(id: ProviderId, on: Boolean) = save { lyricsSources.setEnabled(id, on) }

    /** The screen has asked first. */
    fun clearLyrics() = save { lyrics.clear() }

    /** A write that fails leaves the saved value, which the screen shows. */
    private fun save(write: suspend () -> Unit) {
        viewModelScope.launch { appResultOf { write() } }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
