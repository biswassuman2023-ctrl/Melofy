package com.opentune.app.ui.feature.nowplaying

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.opentune.app.R
import com.opentune.app.domain.model.SongId
import com.opentune.app.playback.sound.PlayingFormat
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Such as "Opus, 48 kHz, about 135 kbps", or "FLAC, lossless, 16-bit, 44.1 kHz, about 900 kbps". Only what is known. */
internal fun PlayingFormat.describe(resources: Resources): String? = listOfNotNull(
    codec,
    if (lossless) resources.getString(R.string.format_lossless) else null,
    bitDepth?.let { resources.getString(R.string.format_bits, it) },
    sampleRate?.let { resources.getString(R.string.format_khz, oneDecimal(it / THOUSAND)) },
    bitrate?.let { resources.getString(R.string.format_kbps, (it / THOUSAND).roundToInt().coerceAtLeast(1)) },
).takeIf { it.isNotEmpty() }?.joinToString()

/** The playing song's real format, for its details; null until it is known, or when it is another song's. */
@Composable
internal fun PlayingFormat?.wordsFor(songId: SongId): String? = this?.takeIf { it.songId == songId }?.describe(LocalResources.current)

private fun oneDecimal(number: Double): String = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(number)

private const val THOUSAND = 1_000.0
