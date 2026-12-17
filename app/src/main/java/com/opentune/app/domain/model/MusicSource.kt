package com.opentune.app.domain.model

/**
 * A music source as Settings shows it: what it is called, and whether it is used for search and
 * for playing. Either use is null when the source can't do it at all.
 */
data class MusicSource(
    val id: ProviderId,
    val name: String,
    val search: SourceUse?,
    val playing: SourceUse?,
    /** Whether it really has lossless songs. */
    val lossless: Boolean = false,
)

/** One use of a source: whether the user has it on, and how it last behaved. */
data class SourceUse(val enabled: Boolean, val health: ProviderHealth)
