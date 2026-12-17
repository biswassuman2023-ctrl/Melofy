package com.opentune.app.domain.repository

import com.opentune.app.domain.model.PlaybackSettings
import kotlinx.coroutines.flow.Flow

/** Keeps how the user wants songs to sound. */
interface PlaybackSettingsRepository {
    /** The saved choices, or the defaults. Emits again whenever they change. */
    val settings: Flow<PlaybackSettings>

    /** Saves what [change] makes of the saved settings, as one step. */
    suspend fun update(change: (PlaybackSettings) -> PlaybackSettings)
}
