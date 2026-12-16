package com.opentune.app.playback.history

import android.os.Handler
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.source.SongUri
import kotlin.time.Duration.Companion.milliseconds

/**
 * Lives on the service's player, so it works with the app closed. Tells [onPlayed] about each play
 * that counts ([PlayTimer]). Only time in which sound really comes out adds up (`isPlaying`):
 * pauses, buffering, seeks, a restored queue and songs that fail add nothing. Player thread only.
 */
class PlayHistoryRecorder(
    private val player: Player,
    private val onPlayed: (SongDetails) -> Unit,
) : Player.Listener {

    private val handler = Handler(player.applicationLooper)
    private val timer = PlayTimer()
    private val check = Runnable { check() }

    /** The song [timer] is about: between two events the player may already be on the next one. */
    private var timed: String? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        timed = mediaItem?.mediaId
        timer.newSong(now(), lengthMs(mediaItem), player.isPlaying)
        check()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        timer.playing(now(), isPlaying)
        check()
    }

    /** The player learns the song's length once it has read the beginning of it. */
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason != Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE) return
        timer.length(player.duration.takeIf { it != C.TIME_UNSET })
        check()
    }

    /** Call before the player is released. */
    fun release() {
        handler.removeCallbacks(check)
        player.removeListener(this)
    }

    private fun check() {
        handler.removeCallbacks(check)
        if (player.currentMediaItem?.mediaId != timed) return // its own event is on the way
        val now = now()
        if (timer.counts(now)) {
            player.currentMediaItem?.songDetails()?.let(onPlayed)
        } else {
            timer.remaining(now)?.let { handler.postDelayed(check, it) }
        }
    }

    private fun lengthMs(item: MediaItem?): Long? =
        player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: item?.songDetails()?.duration?.inWholeMilliseconds

    private fun now(): Long = SystemClock.elapsedRealtime()
}

/** What the queue's item says of its song; null when it isn't a song of Melofy's or has no name. */
internal fun MediaItem.songDetails(): SongDetails? {
    val match = localConfiguration?.uri?.toString()?.let(SongUri::parse)?.match
    val title = mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() } ?: match?.title ?: return null
    if (mediaId.isBlank()) return null
    return SongDetails(
        id = SongId(mediaId),
        title = title,
        artist = mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() } ?: match?.artists?.joinToString(),
        album = mediaMetadata.albumTitle?.toString()?.takeIf { it.isNotBlank() } ?: match?.album,
        artworkUrl = mediaMetadata.artworkUri?.toString(),
        duration = mediaMetadata.durationMs?.takeIf { it > 0 }?.milliseconds ?: match?.duration,
        isrc = match?.isrc,
    )
}
