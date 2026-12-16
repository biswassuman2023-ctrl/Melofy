package com.opentune.app.playback.controller

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import kotlin.time.Duration
import kotlinx.coroutines.flow.StateFlow

/**
 * The UI's only way to playback (CLAUDE.md §3.3). Media3's playlist in the playback service is
 * the queue; this sends commands to it and publishes its [state]. Song ids are unique in the queue
 * (D-3F-1). Every command returns [AppResult.Failure] instead of throwing. Queued songs are named by
 * id, and the service looks them up in its own queue when it applies the command, so a command can't
 * hit another song because positions changed meanwhile.
 */
interface PlaybackController {
    /** Collecting it connects to the service; 5 s after the last collector stops, it disconnects. */
    val state: StateFlow<PlaybackState>

    /**
     * Where playback is right now, for words that follow the sound. Main thread only. It reads what
     * is already known of the service, changes nothing, and never connects by itself: without a
     * connection it says nothing is playing.
     */
    fun moment(): PlaybackMoment

    /** Replaces the queue with [songs] (first copy of each kept) and plays from [startIndex]. */
    suspend fun play(songs: List<Song>, startIndex: Int = 0): AppResult<Unit>

    /** Plays [song] now: jumps to it if queued, else inserts it after the current song (D-3F-6). */
    suspend fun playNow(song: Song): AppResult<Unit>

    /** Puts [songs] right after the current song; queued ones are moved there. */
    suspend fun playNext(songs: List<Song>): AppResult<Unit>

    /** Appends [songs]; queued ones move to the end. An empty queue is prepared, not played. */
    suspend fun addToQueue(songs: List<Song>): AppResult<Unit>

    /** Plays [songId] from the queue; [AppError.NotFound] when it is not there. */
    suspend fun skipToQueueItem(songId: SongId): AppResult<Unit>

    /**
     * Removes [songId], wherever it is in the service's queue by then. Success means it was removed;
     * [AppError.NotFound] that it is not in the queue, and nothing changed.
     */
    suspend fun remove(songId: SongId): AppResult<Unit>

    /**
     * Moves [songId] right after [after] in playlist order, or to the front when [after] is null.
     * Both are looked up in the service's queue when the move is applied. [AppError.NotFound] when
     * either is not there (or they are the same song), and nothing changed.
     */
    suspend fun move(songId: SongId, after: SongId?): AppResult<Unit>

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
