package com.opentune.app.playback.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import com.opentune.app.domain.model.OutputFormat

/**
 * Media3's own renderers and audio sink, set up two ways:
 * - [OutputFormat.FLOAT_32] lets decoders hand over 32-bit float where they and the phone can; the
 *   rest stays 16-bit. Media3 then leaves out every sound processor, skipping silence among them.
 * - Only silence of [SHORTEST_SILENCE_US] and more is shortened. Media3's 0.1 s would cut the rests in music.
 */
@OptIn(UnstableApi::class)
internal class MelofyRenderersFactory(context: Context, output: OutputFormat) : DefaultRenderersFactory(context) {

    init {
        setEnableAudioFloatOutput(output == OutputFormat.FLOAT_32)
    }

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink =
        DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessorChain(DefaultAudioSink.DefaultAudioProcessorChain(emptyArray(), silenceSkipper(), SonicAudioProcessor()))
            .build()

    private fun silenceSkipper() = SilenceSkippingAudioProcessor(
        SHORTEST_SILENCE_US,
        SilenceSkippingAudioProcessor.DEFAULT_SILENCE_RETENTION_RATIO,
        SilenceSkippingAudioProcessor.DEFAULT_MAX_SILENCE_TO_KEEP_DURATION_US,
        SilenceSkippingAudioProcessor.DEFAULT_MIN_VOLUME_TO_KEEP_PERCENTAGE,
        SilenceSkippingAudioProcessor.DEFAULT_SILENCE_THRESHOLD_LEVEL,
    )

    private companion object {
        const val SHORTEST_SILENCE_US = 1_000_000L
    }
}
