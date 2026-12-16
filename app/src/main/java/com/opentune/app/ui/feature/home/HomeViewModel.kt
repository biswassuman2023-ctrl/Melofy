package com.opentune.app.ui.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.PlayHistoryRepository
import com.opentune.app.playback.controller.PlaybackController
import com.opentune.app.playback.controller.PlaybackState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.ZoneId
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

/** Home: the greeting from the phone's clock, the queue as playback holds it, and the last songs played. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val controller: PlaybackController,
    private val clock: Clock,
    history: PlayHistoryRepository,
) : ViewModel() {

    /** The phone's own time zone; tests set another. */
    internal var zone: ZoneId = ZoneId.systemDefault()

    val ui: StateFlow<HomeUiState> =
        combine(greetings(), controller.state.homeStages(), history.lastSongs()) { greeting, stage, recent -> HomeUiState(greeting, stage, recent) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), HomeUiState(greetingNow()))

    /** Plays the song from where it was left, or pauses it; after a problem, tries again. */
    fun togglePlay() {
        viewModelScope.launch { controller.playPause() }
    }

    private fun greetingNow() = greetingAt(clock.instant().atZone(zone))

    /** Checked once a minute, so "afternoon" becomes "evening" while Home is open. */
    private fun greetings(): Flow<Greeting> = flow {
        while (true) {
            emit(greetingNow())
            delay(1.minutes)
        }
    }.distinctUntilChanged()

    /** Home doesn't wait for them, and leaves them out if they can't be read. */
    private fun PlayHistoryRepository.lastSongs(): Flow<List<Song>> =
        recentlyPlayed(RECENT).map { result -> result.getOrNull().orEmpty().map { it.song } }.onStart { emit(emptyList()) }.distinctUntilChanged()

    private companion object {
        const val RECENT = 3
        const val STOP_AFTER_MILLIS = 5_000L
    }
}

/**
 * Playback's queue as Home's stages. Until playback answers, and for [answerWait] after it answers
 * with an empty queue (the saved queue may still be on its way), Home shows [HomeStage.Loading]
 * rather than the first-visit screen; if playback can't be reached within [reachWait] it shows that
 * screen anyway. Once playback is out of reach, the last song stays, paused: Play brings it back.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun Flow<PlaybackState>.homeStages(
    answerWait: Duration = 500.milliseconds,
    reachWait: Duration = 3.seconds,
): Flow<HomeStage> = flow {
    var settled = false
    var last: HomeStage.Listening? = null
    emitAll(
        transformLatest { state ->
            when (val stage = state.toHomeStage()) {
                is HomeStage.Listening -> {
                    settled = true
                    last = stage
                    emit(stage)
                }
                HomeStage.Empty -> {
                    if (!settled) {
                        emit(HomeStage.Loading)
                        delay(answerWait)
                    }
                    settled = true
                    last = null
                    emit(HomeStage.Empty)
                }
                else -> {
                    val kept = last
                    when {
                        kept != null -> emit(kept.copy(now = kept.now as? NowState.Paused ?: NowState.Paused(Duration.ZERO)))
                        settled -> emit(HomeStage.Empty)
                        else -> {
                            emit(HomeStage.Loading)
                            delay(reachWait)
                            settled = true
                            emit(HomeStage.Empty)
                        }
                    }
                }
            }
        },
    )
}.distinctUntilChanged()
