package com.opentune.app.data.repository

import com.opentune.app.core.common.dispatcher.DefaultDispatcher
import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.data.local.dao.LyricsDao
import com.opentune.app.data.local.dao.SongIdentityDao
import com.opentune.app.data.local.entity.LyricsEntity
import com.opentune.app.data.local.entity.LyricsOffsetEntity
import com.opentune.app.data.lyrics.LyricsParser
import com.opentune.app.domain.model.Lyrics
import com.opentune.app.domain.model.LyricsCredit
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.LyricsResult
import com.opentune.app.domain.model.LyricsTiming
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.LyricsRepository
import com.opentune.app.provider.api.LyricsAnswer
import com.opentune.app.provider.api.LyricsFormat
import com.opentune.app.provider.api.LyricsProvider
import com.opentune.app.provider.registry.LyricsProviderRegistry
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Asks the enabled sources in order until one has timed words, and otherwise takes the
 * best-timed answer. Every answer is saved per source: words for [WORDS_FRESH], "doesn't have it"
 * for [NONE_FRESH]. A source that couldn't be asked is never remembered as not having it.
 */
@Singleton
class DefaultLyricsRepository @Inject constructor(
    private val registry: LyricsProviderRegistry,
    private val dao: LyricsDao,
    private val identities: SongIdentityDao,
    private val clock: Clock,
    @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher,
) : LyricsRepository {

    override suspend fun saved(request: LyricsRequest): LyricsResult? = withContext(dispatcher) {
        val rows = rowsOf(request.songId)
        val gathered = Gathered()
        for (provider in registry.enabledProviders()) {
            if (gathered.isBest) break
            val row = rows[provider.id.value]?.takeIf { it.isFresh() } ?: return@withContext null
            gathered += row.read(provider)
        }
        gathered.result()
    }

    override suspend fun find(request: LyricsRequest): LyricsResult = withContext(dispatcher) {
        val rows = rowsOf(request.songId)
        val providers = registry.enabledProviders()
        val gathered = Gathered()
        val finished = withTimeoutOrNull(BUDGET) {
            val refs = Refs(request.songId)
            for (provider in providers) {
                if (gathered.isBest) break
                val row = rows[provider.id.value]?.takeIf { it.isFresh() }
                gathered += row?.read(provider) ?: ask(provider, request, refs.get())
            }
        }
        if (finished == null) gathered += Heard.Nothing
        // Old words are better than none while their source can't be reached.
        if (gathered.isUnknown) providers.mapNotNull { rows[it.id.value]?.read(it) as? Heard.Words }.forEach { gathered += it }
        gathered.result()
    }

    private suspend fun ask(provider: LyricsProvider, request: LyricsRequest, refs: Set<ProviderRef>): Heard {
        // A source that throws is as good as one that can't be reached.
        val answer = when (val outcome = appResultOf { provider.find(request, refs) }) {
            is AppResult.Success -> outcome.value
            is AppResult.Failure -> outcome
        }
        return when (answer) {
            is AppResult.Success -> {
                registry.reportHealth(provider.id, ProviderHealth.Available)
                keep(provider, request, answer.value)
            }
            is AppResult.Failure -> if (answer.error == AppError.NotFound) {
                registry.reportHealth(provider.id, ProviderHealth.Available)
                // Without a length a source may have refused for that alone; ask again when it is known.
                if (request.duration != null) save(row(provider, request, NONE))
                Heard.None
            } else {
                registry.reportHealth(provider.id, ProviderHealth.Degraded(answer.error.toString()))
                Heard.Nothing
            }
        }
    }

    private suspend fun keep(provider: LyricsProvider, request: LyricsRequest, answer: LyricsAnswer): Heard = when (answer) {
        LyricsAnswer.Instrumental -> Heard.Instrumental.also { save(row(provider, request, INSTRUMENTAL)) }
        is LyricsAnswer.Words -> {
            val read = answer.documents.firstNotNullOfOrNull { document ->
                val row = row(provider, request, WORDS).copy(
                    format = document.format.name,
                    text = document.text,
                    sourceUrl = answer.credit.sourceUrl,
                    contributor = answer.credit.contributor,
                    contributorUrl = answer.credit.contributorUrl,
                )
                (row.read(provider) as? Heard.Words)?.let { row to it }
            }
            save(read?.first ?: row(provider, request, NONE))
            read?.second ?: Heard.None
        }
    }

    private fun row(provider: LyricsProvider, request: LyricsRequest, outcome: String) =
        LyricsEntity(request.songId.value, provider.id.value, outcome, fetchedAt = clock.millis())

    private fun LyricsEntity.read(provider: LyricsProvider): Heard {
        if (outcome == INSTRUMENTAL) return Heard.Instrumental
        val format = LyricsFormat.entries.firstOrNull { it.name == format }
        val parsed = if (outcome == WORDS && format != null) LyricsParser.parse(format, text.orEmpty()) else null
        parsed ?: return Heard.None
        return Heard.Words(Lyrics(provider.id, provider.displayName, parsed.timing, parsed.lines, LyricsCredit(sourceUrl, contributor, contributorUrl)))
    }

    private fun LyricsEntity.isFresh(): Boolean {
        val age = (clock.millis() - fetchedAt).milliseconds
        return age >= Duration.ZERO && age < if (outcome == NONE) NONE_FRESH else WORDS_FRESH
    }

    /** Storage that fails only costs a request next time. */
    private suspend fun save(row: LyricsEntity) {
        appResultOf { dao.save(row, MAX_SONGS) }
    }

    private suspend fun rowsOf(songId: SongId): Map<String, LyricsEntity> =
        appResultOf { dao.forSong(songId.value) }.getOrNull().orEmpty().associateBy { it.providerId }

    /** The song's own refs, read once and only if a source has to be asked. */
    private inner class Refs(private val songId: SongId) {
        private var read: Set<ProviderRef>? = null

        suspend fun get(): Set<ProviderRef> = read ?: appResultOf {
            identities.findBySongId(songId.value).mapNotNull { row ->
                runCatching { ProviderRef(ProviderId(row.providerId), row.externalId) }.getOrNull()
            }.toSet()
        }.getOrNull().orEmpty().also { read = it }
    }

    override fun offset(songId: SongId, source: ProviderId): Flow<Duration> =
        dao.offset(songId.value, source.value).map { (it ?: 0).milliseconds }.distinctUntilChanged()

    override suspend fun setOffset(songId: SongId, source: ProviderId, offset: Duration) {
        appResultOf {
            if (offset == Duration.ZERO) {
                dao.deleteOffset(songId.value, source.value)
            } else {
                dao.saveOffset(LyricsOffsetEntity(songId.value, source.value, offset.inWholeMilliseconds))
            }
        }
    }

    override val savedSongs: Flow<Int> = dao.songsWithWords().distinctUntilChanged()

    override suspend fun clear() = dao.clear()

    companion object {
        const val MAX_SONGS = 500
        val BUDGET = 8.seconds
        val WORDS_FRESH = 30.days
        val NONE_FRESH = 7.days
        private const val WORDS = "WORDS"
        private const val INSTRUMENTAL = "INSTRUMENTAL"
        private const val NONE = "NONE"
    }
}

/** What one source said. */
private sealed interface Heard {
    data class Words(val lyrics: Lyrics) : Heard
    data object Instrumental : Heard
    data object None : Heard

    /** It couldn't be asked. */
    data object Nothing : Heard
}

/** The answers so far, best first. */
private class Gathered {
    private var best: Lyrics? = null
    private var instrumental = false
    private var silent = false

    val isBest: Boolean get() = best?.timing == LyricsTiming.WORDS
    val isUnknown: Boolean get() = best == null && silent

    operator fun plusAssign(heard: Heard) {
        when (heard) {
            is Heard.Words -> best = best?.takeIf { it.timing >= heard.lyrics.timing } ?: heard.lyrics
            Heard.Instrumental -> instrumental = true
            Heard.None -> Unit
            Heard.Nothing -> silent = true
        }
    }

    fun result(): LyricsResult = best?.let { LyricsResult.Found(it) } ?: when {
        instrumental -> LyricsResult.Instrumental
        silent -> LyricsResult.Unreachable
        else -> LyricsResult.NotFound
    }
}
