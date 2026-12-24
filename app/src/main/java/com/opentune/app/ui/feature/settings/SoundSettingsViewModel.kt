package com.opentune.app.ui.feature.settings

import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.repository.MusicServerRepository
import com.opentune.app.domain.repository.MusicSourcesRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import com.opentune.app.playback.sound.DeviceEqualizer
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [settings] is null until it has been read. */
@Immutable
data class SoundUiState(
    val settings: PlaybackSettings? = null,
    /** Whether a source used for playing really has lossless songs. */
    val losslessExists: Boolean = false,
    val hasEqualizer: Boolean = false,
    /** The user's own server, the one source that can have lossless songs. */
    val server: MusicServer? = null,
) {
    /** Lossless was chosen, but nothing can give it, so the best there is plays. */
    val losslessMissing: Boolean
        get() = !losslessExists && settings != null && QualityChoice.LOSSLESS in setOf(settings.wifiQuality, settings.mobileQuality)
}

/** How songs sound. Every choice is saved at once, and the screen shows what was saved. */
@HiltViewModel
class SoundSettingsViewModel @Inject constructor(
    private val settings: PlaybackSettingsRepository,
    sources: MusicSourcesRepository,
    servers: MusicServerRepository,
    private val equalizer: DeviceEqualizer,
) : ViewModel() {

    val ui: StateFlow<SoundUiState> =
        combine(settings.settings, sources.sources, servers.server) { saved, all, server ->
            SoundUiState(saved, all.any { it.lossless && it.playing?.enabled == true }, equalizer.panel() != null, server)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), SoundUiState())

    fun setWifiQuality(quality: QualityChoice) = save { it.copy(wifiQuality = quality) }

    fun setMobileQuality(quality: QualityChoice) = save { it.copy(mobileQuality = quality) }

    /** 32-bit float turns skipping silence off. */
    fun setOutput(output: OutputFormat) = save { it.withOutput(output) }

    /** On goes back to 16-bit. */
    fun setSkipSilence(on: Boolean) = save { it.withSkipSilence(on) }

    /** The phone's own equaliser, for the sound as it is now. */
    fun equalizerPanel(): Intent? = equalizer.panel()

    private fun save(change: (PlaybackSettings) -> PlaybackSettings) {
        viewModelScope.launch { appResultOf { settings.update(change) } }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
