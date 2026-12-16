package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.MusicSource
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.SourceUse

/** Settings: only what really changes something. Null parts haven't been read yet and aren't shown. */
@Immutable
data class SettingsUiState(
    val appearance: Appearance? = null,
    val sources: List<MusicSource> = emptyList(),
    /** How many recent searches there are to clear. */
    val recentSearches: Int? = null,
    /** Whether plays are remembered. */
    val rememberPlays: Boolean? = null,
    /** How many songs Recently played holds; null when that can't be read. */
    val recentlyPlayed: Int? = null,
    val lyrics: LyricsSettings? = null,
)

/** What a source's switch says under its name. */
enum class UseStatus {
    WORKING,
    TROUBLE,
    NOT_CHECKED,

    /** Off, and another source still does this. */
    OFF,

    /** Off, and nothing else does this: search finds nothing, or songs don't play. */
    OFF_NOTHING_LEFT,
}

/** [all] is every source's same use (search, or playing), this one's included. */
fun SourceUse.status(all: List<SourceUse>): UseStatus = when {
    !enabled -> if (all.any { it.enabled }) UseStatus.OFF else UseStatus.OFF_NOTHING_LEFT
    else -> when (health) {
        ProviderHealth.Available -> UseStatus.WORKING
        is ProviderHealth.Degraded, is ProviderHealth.Unavailable -> UseStatus.TROUBLE
        ProviderHealth.Unknown -> UseStatus.NOT_CHECKED
    }
}
