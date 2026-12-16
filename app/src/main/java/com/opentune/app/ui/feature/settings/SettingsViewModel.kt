package com.opentune.app.ui.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ThemeChoice
import com.opentune.app.domain.repository.AppearanceRepository
import com.opentune.app.domain.repository.HistorySettingRepository
import com.opentune.app.domain.repository.MusicSourcesRepository
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.domain.repository.SearchHistoryRepository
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
 * that couldn't be saved goes back by itself. Nothing here contacts a music source.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val appearance: AppearanceRepository,
    private val sources: MusicSourcesRepository,
    private val history: SearchHistoryRepository,
    private val historySetting: HistorySettingRepository,
    private val plays: PlayHistoryRepository,
) : ViewModel() {

    val ui: StateFlow<SettingsUiState> =
        combine(
            appearance.appearance,
            sources.sources,
            history.recentSearches.map { it.size },
            historySetting.rememberPlays,
            plays.recentlyPlayed().map { it.getOrNull()?.size },
            ::SettingsUiState,
        ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), SettingsUiState())

    fun setTheme(theme: ThemeChoice) = save { appearance.setTheme(theme) }

    fun setSolidPanels(on: Boolean) = save { appearance.setSolidPanels(on) }

    fun setLessMotion(on: Boolean) = save { appearance.setLessMotion(on) }

    fun setUsedForSearch(id: ProviderId, on: Boolean) = save { sources.setUsedForSearch(id, on) }

    fun setUsedForPlaying(id: ProviderId, on: Boolean) = save { sources.setUsedForPlaying(id, on) }

    /** The screen has asked first. */
    fun clearRecentSearches() = save { history.clear() }

    /** Off stops remembering; what is already there stays until it is cleared. */
    fun setRememberPlays(on: Boolean) = save { historySetting.setRememberPlays(on) }

    /** The screen has asked first. */
    fun clearRecentlyPlayed() = save { plays.clear() }

    /** A write that fails leaves the saved value, which the screen shows. */
    private fun save(write: suspend () -> Unit) {
        viewModelScope.launch { appResultOf { write() } }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
