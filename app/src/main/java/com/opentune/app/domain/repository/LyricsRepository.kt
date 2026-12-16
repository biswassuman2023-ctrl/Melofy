package com.opentune.app.domain.repository

import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.LyricsResult
import com.opentune.app.domain.model.LyricsSource
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.SongId
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow

/** The words of songs: found on the approved sources, then kept on the phone. */
interface LyricsRepository {
    /** What the phone already knows, without asking anyone; null when a source would have to be asked. */
    suspend fun saved(request: LyricsRequest): LyricsResult?

    /** Looks for the words of exactly this recording, on the phone first. Ends within a few seconds. */
    suspend fun find(request: LyricsRequest): LyricsResult

    /** How much later than the source says this song's words should come; negative for sooner. */
    fun offset(songId: SongId, source: ProviderId): Flow<Duration>

    suspend fun setOffset(songId: SongId, source: ProviderId, offset: Duration)

    /** How many songs' words are kept. */
    val savedSongs: Flow<Int>

    /** Forgets every song's words and timing changes. */
    suspend fun clear()
}

/** The lyrics sources, for Settings. Nothing here contacts one. */
interface LyricsSourcesRepository {
    /** In the order they are asked. */
    val sources: Flow<List<LyricsSource>>

    suspend fun setEnabled(id: ProviderId, enabled: Boolean)
}

/** Whether lyrics are shown, and so looked for, at all. */
interface LyricsSettingRepository {
    val showLyrics: Flow<Boolean>

    suspend fun setShowLyrics(enabled: Boolean)
}

/** The lyrics sources' own switches and order, apart from the music sources'. */
interface LyricsProviderSettingsRepository : ProviderSettingsRepository
