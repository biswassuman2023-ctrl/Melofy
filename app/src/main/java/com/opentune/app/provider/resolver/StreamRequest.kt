package com.opentune.app.provider.resolver

import com.opentune.app.domain.model.MatchMetadata
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId

/**
 * What the player asks [PlaybackResolver] for: the song, its provider refs in order, and optional
 * [match] metadata for finding the same recording elsewhere (CLAUDE.md §8.5). In 3E.2 the
 * metadata is only carried through; the resolver plays the direct refs exactly as before.
 */
data class StreamRequest(
    val songId: SongId,
    val refs: List<ProviderRef>,
    val match: MatchMetadata? = null,
)
