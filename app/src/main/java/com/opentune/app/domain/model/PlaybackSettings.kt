package com.opentune.app.domain.model

/**
 * How the user wants songs to sound. Without a choice it is what Melofy always did: high quality
 * everywhere, 16-bit output, nothing skipped.
 *
 * Android's player can't shorten silence in 32-bit float output, so the two exclude each other:
 * [withOutput] and [withSkipSilence] settle it in favour of the newer choice.
 */
data class PlaybackSettings(
    /** On a connection without a data limit. */
    val wifiQuality: QualityChoice = QualityChoice.HIGH,
    /** On mobile data, and on any other connection with a data limit. */
    val mobileQuality: QualityChoice = QualityChoice.HIGH,
    val output: OutputFormat = OutputFormat.PCM_16,
    val skipSilence: Boolean = false,
    /** Whether songs may be fetched to keep on a connection with a data limit. */
    val downloadOnMobile: Boolean = false,
    /** Whether a song is played from the user's own server when the same recording is there. */
    val preferOwnServer: Boolean = false,
) {
    init {
        require(!skipSilence || output == OutputFormat.PCM_16) { "Skipping silence needs 16-bit output" }
    }

    fun withOutput(output: OutputFormat): PlaybackSettings =
        copy(output = output, skipSilence = skipSilence && output == OutputFormat.PCM_16)

    fun withSkipSilence(enabled: Boolean): PlaybackSettings =
        copy(skipSilence = enabled, output = if (enabled) OutputFormat.PCM_16 else output)
}

/** What the user picks; [AUTOMATIC] follows how well the connection keeps up. */
enum class QualityChoice { AUTOMATIC, LOW, MEDIUM, HIGH, LOSSLESS }

/** How the player hands sound to Android. It says nothing about how good the source is. */
enum class OutputFormat { PCM_16, FLOAT_32 }
