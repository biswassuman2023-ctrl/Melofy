package com.opentune.app.playback.state

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.MediaItem

/**
 * Feeds the service player's events to [QueueSaveScheduler] (CLAUDE.md §3.4): a save after every
 * playlist change (songs added, removed, moved or replaced, shuffle order changed), a new current
 * song, shuffle or repeat switched, pause, stop, end, error and seek; and the position timer
 * while playing.
 */
class QueuePersister(private val scheduler: QueueSaveScheduler) : Player.Listener {

    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) scheduler.changed()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = scheduler.changed()

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = scheduler.changed()

    override fun onRepeatModeChanged(repeatMode: Int) = scheduler.changed()

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        scheduler.playingChanged(isPlaying)
        if (!isPlaying) scheduler.changed() // paused, stopped, ended, stalled or failed: save where it is
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) scheduler.changed()
    }

    override fun onPlayerError(error: PlaybackException) = scheduler.changed()

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
            scheduler.changed()
        }
    }
}
