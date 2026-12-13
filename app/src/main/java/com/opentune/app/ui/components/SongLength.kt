package com.opentune.app.ui.components

import java.util.Locale
import kotlin.time.Duration

/** A song's length as a clock reads it: 3:07, or 1:02:45 past an hour. Null when unknown. */
fun Duration?.songLength(): String? {
    if (this == null || !isPositive()) return null
    val seconds = inWholeSeconds
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    val rest = seconds % SECONDS_PER_MINUTE
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, rest)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, rest)
    }
}

private const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3_600L
