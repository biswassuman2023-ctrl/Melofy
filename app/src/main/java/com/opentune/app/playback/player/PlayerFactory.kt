package com.opentune.app.playback.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.opentune.app.domain.model.OutputFormat
import com.opentune.app.playback.source.SongStreamDataSource
import com.opentune.app.playback.source.StreamLoadErrorPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Builds Melofy's streaming [ExoPlayer]: music audio attributes with audio-focus handling, pause
 * when headphones are unplugged, and items opened through [SongStreamDataSource] with
 * [StreamLoadErrorPolicy]. Network wake mode holds wake and Wi-Fi locks while playing, so
 * streaming continues with the screen off (needs `WAKE_LOCK`). The caller owns the player and
 * must release it.
 */
@OptIn(UnstableApi::class)
class PlayerFactory @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dataSourceFactory: SongStreamDataSource.Factory,
) {
    /** [output] can't be changed later: Media3 fixes it when the player is built. */
    fun create(output: OutputFormat = OutputFormat.PCM_16): ExoPlayer {
        // An MP3 that a music server makes on the way has no table to seek by, so its steady rate is used.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractors)
            .setLoadErrorHandlingPolicy(StreamLoadErrorPolicy())
        return ExoPlayer.Builder(context, MelofyRenderersFactory(context, output))
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(MUSIC_ATTRIBUTES, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    private companion object {
        val MUSIC_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
    }
}
