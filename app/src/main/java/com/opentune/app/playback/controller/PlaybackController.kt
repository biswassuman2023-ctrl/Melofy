package com.opentune.app.playback.controller

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.Song
import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow

/**
 * The UI's only way to playback (CLAUDE.md §3.3). Media3's playlist in the playback service is
 * the queue; this sends commands to it and publishes its [state]. Song ids are unique in the queue
 * (D-3F-1). Every command returns [AppResult.Failure] instead of throwing (an index outside the
 * queue, or no connection to the service). Indices are playlist positions, as in [PlaybackState.queue].
 */
interface PlaybackController {
    /** Collecting it connects to the service; 5 s after the last collector stops, it disconnects. */
    val state: StateFlow<PlaybackState>

    /** Replaces the queue with [songs] (first copy of each kept) and plays from [startIndex]. */
    suspend fun play(songs: List<Song>, startIndex: Int = 0): AppResult<Unit>

    /** Plays [song] now: jumps to it if queued, else inserts it after the current song (D-3F-6). */
    suspend fun playNow(song: Song): AppResult<Unit>

    /** Puts [songs] right after the current song; queued ones are moved there. */
    suspend fun playNext(songs: List<Song>): AppResult<Unit>

    /** Appends [songs]; queued ones move to the end. An empty queue is prepared, not played. */
    suspend fun addToQueue(songs: List<Song>): AppResult<Unit>

    /** Plays the queue item at [index]. */
    suspend fun skipToQueueItem(index: Int): AppResult<Unit>

    suspend fun remove(index: Int): AppResult<Unit>

    /** Moves the item at [from] so that it ends up at [to]. */
    suspend fun move(from: Int, to: Int): AppResult<Unit>

    suspend fun clearQueue(): AppResult<Unit>

    /** Pauses when playing; otherwise plays, preparing again after an error (a retry) or restarting after the end. */
    suspend fun playPause(): AppResult<Unit>

    suspend fun seekTo(position: Duration): AppResult<Unit>

    suspend fun skipToNext(): AppResult<Unit>

    /** Restarts the song when more than 3 s in, else goes to the previous one (Media3's rule). */
    suspend fun skipToPrevious(): AppResult<Unit>

    suspend fun setShuffle(enabled: Boolean): AppResult<Unit>

    /** OFF → ALL → ONE → OFF. */
    suspend fun cycleRepeat(): AppResult<Unit>
}
