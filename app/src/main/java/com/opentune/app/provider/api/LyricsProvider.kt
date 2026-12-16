package com.opentune.app.provider.api

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.LyricsCredit
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef

/** How a lyrics document is written. The names are stored with saved lyrics, so they never change. */
enum class LyricsFormat { LRC, LYRICSFILE, TTML, PLAIN }

/** Lyrics as a source sent them, not read yet. */
data class LyricsDocument(val format: LyricsFormat, val text: String)

/** A source's answer about one recording, which the source has checked is the one asked for. */
sealed interface LyricsAnswer {
    /** The same words in one or more formats, the most precise first. */
    data class Words(val documents: List<LyricsDocument>, val credit: LyricsCredit) : LyricsAnswer

    data object Instrumental : LyricsAnswer
}

/**
 * A source of lyrics (CLAUDE.md §8.8). Each needs the maintainer's approval and can be switched
 * off on its own. Nothing here gives any right to play a song.
 */
interface LyricsProvider {
    val id: ProviderId
    val displayName: String

    /** Asked before sources with a higher one, unless the user's own order says otherwise. */
    val rank: Int

    /**
     * Looks up the recording in [request]; [refs] are what the song is called at its own sources.
     * `NotFound` means this source doesn't have it, every other failure that nobody knows.
     */
    suspend fun find(request: LyricsRequest, refs: Set<ProviderRef>): AppResult<LyricsAnswer>
}
