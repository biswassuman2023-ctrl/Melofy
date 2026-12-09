package com.opentune.app.domain.model

import java.time.Instant

/**
 * A recording on another provider that the matcher accepted as the same recording as song
 * [songId] (CLAUDE.md §8.5). Kept apart from song identity: a match can be dropped (the track
 * vanished, or [matcherVersion] is outdated) without changing which refs belong to the song.
 */
data class SongMatch(
    val songId: SongId,
    val ref: ProviderRef,
    val confidence: Double,
    val matcherVersion: Int,
    val matchedAt: Instant,
) {
    init {
        require(confidence > 0.0 && confidence <= 1.0) { "Match confidence must be in (0, 1], was $confidence" }
        require(matcherVersion >= 1) { "Matcher version must be at least 1, was $matcherVersion" }
    }
}
