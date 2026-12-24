package com.opentune.app.ui.components

import android.content.res.Resources
import com.opentune.app.R
import com.opentune.app.domain.model.SourceFormat
import com.opentune.app.playback.sound.PlayingFormat
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Such as "Opus, 48 kHz, about 135 kbps", or "FLAC, lossless, 16-bit, 44.1 kHz, about 900 kbps". Only what is known. */
internal fun PlayingFormat.describe(resources: Resources): String? =
    resources.formatWords(codec, if (lossless) resources.getString(R.string.format_lossless) else null, bitDepth, sampleRate, bitrate)

/** The same for what a source says of its file. It never says "lossless": only the sound itself can. */
internal fun SourceFormat.describe(resources: Resources): String? = resources.formatWords(codec, null, bitDepth, sampleRate, bitrate)

private fun Resources.formatWords(codec: String?, lossless: String?, bitDepth: Int?, sampleRate: Int?, bitrate: Int?): String? = listOfNotNull(
    codec,
    lossless,
    bitDepth?.let { getString(R.string.format_bits, it) },
    sampleRate?.let { getString(R.string.format_khz, oneDecimal(it / THOUSAND)) },
    bitrate?.let { getString(R.string.format_kbps, (it / THOUSAND).roundToInt().coerceAtLeast(1)) },
).takeIf { it.isNotEmpty() }?.joinToString()

private fun oneDecimal(number: Double): String = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1 }.format(number)

private const val THOUSAND = 1_000.0
