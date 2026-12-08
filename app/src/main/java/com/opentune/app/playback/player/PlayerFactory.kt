package com.opentune.app.playback.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.opentune.app.playback.source.SongStreamDataSource
import com.opentune.app.playback.source.StreamLoadErrorPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Builds Melofy's streaming [ExoPlayer]: music audio attributes with audio-focus handling, pause
 * when headphones are unplugged, and items opened through [SongStreamDataSource] with
 * [StreamLoadErrorPolicy]. The caller owns the player and must release it. Wake/Wi-Fi locks
 * (network wake mode) come with the background service in Phase 3C.
 */
@OptIn(UnstableApi::class)
class PlayerFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dataSourceFactory: SongStreamDataSource.Factory,
) {
    fun create(): ExoPlayer {
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            .setLoadErrorHandlingPolicy(StreamLoadErrorPolicy())
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(MUSIC_ATTRIBUTES, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    private companion object {
        val MUSIC_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }
}
