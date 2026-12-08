package com.opentune.app.playback.player

import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.opentune.app.domain.model.Song
import com.opentune.app.playback.source.SongUri

/**
 * The player item for this song: media id = Melofy [Song.id], URI = [SongUri] (never a stream
 * URL), plus display metadata for notifications and controllers.
 */
fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.value)
    .setUri(SongUri(id, refs.toList()).toUriString())
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artists.joinToString { it.name }.ifEmpty { null })
            .setAlbumTitle(album?.title)
            .setArtworkUri(artwork?.url?.toUri())
            .setDurationMs(duration?.inWholeMilliseconds)
            .build(),
    )
    .build()
