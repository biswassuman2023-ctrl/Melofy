package com.opentune.app.ui.feature.lyrics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.LyricsResult
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.repository.LyricsRepository
import com.opentune.app.domain.repository.LyricsSettingRepository
import com.opentune.app.domain.repository.LyricsSourcesRepository
import com.opentune.app.playback.controller.PlaybackController
import com.opentune.app.playback.controller.PlaybackMoment
import com.opentune.app.playback.controller.PlaybackState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The words of the song that plays. They are looked for only once the player has been opened, so a
 * song heard with the player shut is never told to a lyrics source.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val controller: PlaybackController,
    private val lyrics: LyricsRepository,
    setting: LyricsSettingRepository,
    sources: LyricsSourcesRepository,
) : ViewModel() {
    private val playerOpen = MutableStateFlow(false)
    private val retries = MutableStateFlow(0)

    private val song: Flow<LyricsRequest?> = controller.state.map { it.request() }.distinctUntilChanged()

    /** The sources switched on; none while lyrics are off. */
    private val using: Flow<Set<ProviderId>> = combine(setting.showLyrics, sources.sources) { show, all ->
        if (show) all.filter { it.use.enabled }.map { it.id }.toSet() else emptySet()
    }.distinctUntilChanged()

    val ui: StateFlow<LyricsUiState> =
        combine(song, using, playerOpen, retries) { song, using, open, retry -> Wanted(song, using, open, retry) }
            .distinctUntilChanged()
            .flatMapLatest { wanted ->
                val song = wanted.song
                when {
                    song == null || wanted.using.isEmpty() -> flowOf(LyricsUiState(song?.songId))
                    !wanted.open -> flowOf(LyricsUiState(song.songId, LyricsStage.Loading))
                    else -> wordsOf(song)
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), LyricsUiState())

    private fun wordsOf(song: LyricsRequest): Flow<LyricsUiState> = flow {
        val known = lyrics.saved(song)
        if (known == null) {
            emit(LyricsUiState(song.songId, LyricsStage.Loading))
            delay(SETTLE_MILLIS) // songs skipped past aren't asked about
        }
        emitAll(shown(song, known ?: lyrics.find(song)))
    }

    private fun shown(song: LyricsRequest, result: LyricsResult): Flow<LyricsUiState> {
        val stage = when (result) {
            is LyricsResult.Found -> LyricsStage.Ready(result.lyrics)
            LyricsResult.Instrumental -> LyricsStage.Instrumental
            LyricsResult.NotFound -> LyricsStage.NotFound
            LyricsResult.Unreachable -> LyricsStage.Unreachable
        }
        if (stage !is LyricsStage.Ready) return flowOf(LyricsUiState(song.songId, stage))
        return lyrics.offset(song.songId, stage.lyrics.source).map { LyricsUiState(song.songId, stage, it) }
    }

    /** Where playback is right now; read for every frame that shows moving words. */
    fun moment(): PlaybackMoment = controller.moment()

    fun setPlayerOpen(open: Boolean) {
        playerOpen.value = open
    }

    fun retry() = retries.update { it + 1 }

    /** Moves this song's words [by] later (or sooner), and remembers it. Zero puts them back. */
    fun shiftWords(by: Duration) {
        val shown = ui.value
        val song = shown.songId ?: return
        val source = (shown.stage as? LyricsStage.Ready)?.lyrics?.source ?: return
        val offset = if (by == Duration.ZERO) Duration.ZERO else (shown.offset + by).coerceIn(-LARGEST_OFFSET, LARGEST_OFFSET)
        viewModelScope.launch { lyrics.setOffset(song, source, offset) }
    }

    private data class Wanted(val song: LyricsRequest?, val using: Set<ProviderId>, val open: Boolean, val retry: Int)

    companion object {
        val OFFSET_STEP = 100.milliseconds
        val LARGEST_OFFSET = 5.seconds
        private const val SETTLE_MILLIS = 400L
        private const val STOP_AFTER_MILLIS = 5_000L
    }
}

/** Whole seconds, because playback's own length differs from the song's by a few milliseconds. */
private fun PlaybackState.request(): LyricsRequest? {
    val entry = currentEntry ?: return null
    val length = (entry.duration ?: duration)?.inWholeSeconds?.seconds
    return LyricsRequest(entry.songId, entry.title, entry.artistLine, entry.album, length)
}
