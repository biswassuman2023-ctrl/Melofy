package com.opentune.app.domain.repository

import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.ProviderId
import kotlinx.coroutines.flow.Flow

/**
 * The music sources Melofy has, for Settings. Search and playing are kept apart, as the providers'
 * own settings are; turning one off never touches the other. Nothing here contacts a source.
 */
interface MusicSourcesRepository {
    /** Every source, in the order Melofy asks them. Emits again whenever a setting or health changes. */
    val sources: Flow<List<MusicSource>>

    suspend fun setUsedForSearch(id: ProviderId, enabled: Boolean)

    suspend fun setUsedForPlaying(id: ProviderId, enabled: Boolean)
}
