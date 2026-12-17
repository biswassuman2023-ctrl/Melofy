package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.repository.DownloadsRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [onMobile] is null until it is known. [songs] counts those still to come too; [bytes] is what is on the phone. */
@Immutable
data class DownloadSettingsUi(val onMobile: Boolean? = null, val songs: Int = 0, val bytes: Long = 0)

@HiltViewModel
class DownloadSettingsViewModel @Inject constructor(
    private val downloads: DownloadsRepository,
    private val settings: PlaybackSettingsRepository,
) : ViewModel() {

    val ui: StateFlow<DownloadSettingsUi> =
        combine(settings.settings, downloads.downloads()) { settings, read ->
            val songs = read.getOrNull().orEmpty()
            DownloadSettingsUi(settings.downloadOnMobile, songs.size, songs.sumOf { it.bytes ?: 0 })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), DownloadSettingsUi())

    fun setOnMobile(on: Boolean) {
        viewModelScope.launch { appResultOf { settings.update { it.copy(downloadOnMobile = on) } } }
    }

    /** The screen has asked first. */
    fun removeAll() {
        viewModelScope.launch { downloads.removeAll() }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
