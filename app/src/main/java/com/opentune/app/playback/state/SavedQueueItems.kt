package com.opentune.app.playback.state

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.opentune.app.domain.model.SavedQueueEntry
import com.opentune.app.domain.model.SavedRepeatMode
import com.opentune.app.playback.player.shuffledPlayingOrder

/**
 * The player item for a saved song: the mirror of `Song.toMediaItem()`. The song address is used
 * exactly as saved (never rebuilt), so refs and match metadata come back unchanged.
 */
fun SavedQueueEntry.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(songId)
    .setUri(songUri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artworkUrl?.toUri())
            .setDurationMs(durationMs)
            .build(),
    )
    .build()

/** Reads what is saved from the player (call on its thread). */
fun Player.captureQueue(): PlayerCapture = PlayerCapture(
    items = (0 until mediaItemCount).map { getMediaItemAt(it).toCapturedItem() },
    currentIndex = currentMediaItemIndex,
    positionMs = currentPosition,
    shuffleEnabled = shuffleModeEnabled,
    shuffledOrder = shuffledPlayingOrder().toList(),
    repeatMode = when (repeatMode) {
        Player.REPEAT_MODE_ONE -> SavedRepeatMode.ONE
        Player.REPEAT_MODE_ALL -> SavedRepeatMode.ALL
        else -> SavedRepeatMode.OFF
    },
)

/** Media3's repeat constant for a saved mode. */
fun SavedRepeatMode.toMedia3(): Int = when (this) {
    SavedRepeatMode.OFF -> Player.REPEAT_MODE_OFF
    SavedRepeatMode.ONE -> Player.REPEAT_MODE_ONE
    SavedRepeatMode.ALL -> Player.REPEAT_MODE_ALL
}

private fun MediaItem.toCapturedItem(): CapturedItem = CapturedItem(
    mediaId = mediaId,
    uri = localConfiguration?.uri?.toString(),
    title = mediaMetadata.title?.toString(),
    artist = mediaMetadata.artist?.toString(),
    album = mediaMetadata.albumTitle?.toString(),
    artworkUrl = mediaMetadata.artworkUri?.toString(),
    durationMs = mediaMetadata.durationMs,
)
