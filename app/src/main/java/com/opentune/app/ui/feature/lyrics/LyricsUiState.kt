package com.opentune.app.ui.feature.lyrics

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.Lyrics
import com.opentune.app.domain.model.SongId
import kotlin.time.Duration

/** The words of one song, as the player shows them. */
@Immutable
data class LyricsUiState(
    /** The song these are for. Nothing is drawn while another one plays. */
    val songId: SongId? = null,
    val stage: LyricsStage = LyricsStage.Off,
    /** How much later than the source says the words come; negative for sooner. */
    val offset: Duration = Duration.ZERO,
) {
    val isOn: Boolean get() = stage != LyricsStage.Off
}

@Immutable
sealed interface LyricsStage {
    /** Lyrics or all their sources are switched off, or nothing plays: there is no way in. */
    data object Off : LyricsStage

    data object Loading : LyricsStage

    class Ready(val lyrics: Lyrics) : LyricsStage {
        val timeline = LyricsTimeline(lyrics)
    }

    data object Instrumental : LyricsStage

    data object NotFound : LyricsStage

    data object Unreachable : LyricsStage
}
