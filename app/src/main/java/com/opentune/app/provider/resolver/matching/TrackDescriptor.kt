package com.opentune.app.provider.resolver.matching

import kotlin.time.Duration

/**
 * The metadata the matcher compares: the requested song on one side, a provider's search result
 * on the other. Plain values as the provider gave them; the matcher normalises everything itself,
 * so the matcher stays independent of providers and Android.
 *
 * [live] is true only when a provider's structured data says the recording is live (for example an
 * album or release type "live"); words in the title or album are read by the matcher itself.
 */
data class TrackDescriptor(
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val duration: Duration? = null,
    val isrc: String? = null,
    val live: Boolean = false,
)

/** ISRC rules shared by the matcher and its tests. */
object Isrc {
    private val SHAPE = Regex("^[A-Z]{2}[A-Z0-9]{3}[0-9]{7}$")
    private val SEPARATORS = Regex("[\\s\\-_.]")

    /** Upper case without separators, or null unless it has the ISRC shape (CC-XXX-YY-NNNNN). */
    fun normalize(value: String?): String? =
        value?.uppercase()?.replace(SEPARATORS, "")?.takeIf { SHAPE.matches(it) }
}
