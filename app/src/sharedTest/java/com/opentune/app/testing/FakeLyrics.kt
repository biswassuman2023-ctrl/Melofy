package com.opentune.app.testing

import com.opentune.app.core.common.result.AppError
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.LyricLine
import com.opentune.app.domain.model.LyricWord
import com.opentune.app.domain.model.Lyrics
import com.opentune.app.domain.model.LyricsCredit
import com.opentune.app.domain.model.LyricsRequest
import com.opentune.app.domain.model.LyricsResult
import com.opentune.app.domain.model.LyricsSource
import com.opentune.app.domain.model.LyricsTiming
import com.opentune.app.domain.model.ProviderHealth
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.model.SourceUse
import com.opentune.app.domain.repository.LyricsRepository
import com.opentune.app.domain.repository.LyricsSettingRepository
import com.opentune.app.domain.repository.LyricsSourcesRepository
import com.opentune.app.provider.api.LyricsAnswer
import com.opentune.app.provider.api.LyricsProvider
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Lyrics in memory: what each song has, what is already saved, and every request made. */
class FakeLyricsRepository : LyricsRepository {
    val results = mutableMapOf<SongId, LyricsResult>()
    val saved = mutableMapOf<SongId, LyricsResult>()
    val asked = mutableListOf<LyricsRequest>()

    /** While set, [find] waits for it. */
    var hold: CompletableDeferred<Unit>? = null
    private val offsets = MutableStateFlow<Map<Pair<SongId, ProviderId>, Duration>>(emptyMap())
    override val savedSongs = MutableStateFlow(0)

    override suspend fun saved(request: LyricsRequest): LyricsResult? = saved[request.songId]

    override suspend fun find(request: LyricsRequest): LyricsResult {
        asked += request
        hold?.await()
        return results[request.songId] ?: LyricsResult.NotFound
    }

    override fun offset(songId: SongId, source: ProviderId): Flow<Duration> = offsets.map { it[songId to source] ?: Duration.ZERO }

    override suspend fun setOffset(songId: SongId, source: ProviderId, offset: Duration) =
        offsets.update { it + ((songId to source) to offset) }

    override suspend fun clear() {
        savedSongs.value = 0
    }
}

class InMemoryLyricsSetting(on: Boolean = true) : LyricsSettingRepository {
    override val showLyrics = MutableStateFlow(on)

    override suspend fun setShowLyrics(enabled: Boolean) {
        showLyrics.value = enabled
    }
}

class InMemoryLyricsSources(vararg names: String = arrayOf("Unison", "LRCLIB")) : LyricsSourcesRepository {
    override val sources = MutableStateFlow(
        names.map { LyricsSource(ProviderId(it.lowercase()), it, SourceUse(true, ProviderHealth.Unknown)) },
    )

    override suspend fun setEnabled(id: ProviderId, enabled: Boolean) = sources.update { all ->
        all.map { if (it.id == id) it.copy(use = it.use.copy(enabled = enabled)) else it }
    }
}

/** A lyrics source that answers what a test tells it. */
class ScriptedLyricsProvider(name: String = "scripted", override val rank: Int = 0) : LyricsProvider {
    override val id = ProviderId(name)
    override val displayName = name.replaceFirstChar { it.uppercase() }
    var answer: AppResult<LyricsAnswer> = AppResult.Failure(AppError.NotFound)
    var onFind: suspend () -> Unit = {}
    val asked = mutableListOf<Pair<LyricsRequest, Set<ProviderRef>>>()

    override suspend fun find(request: LyricsRequest, refs: Set<ProviderRef>): AppResult<LyricsAnswer> {
        asked += request to refs
        onFind()
        return answer
    }
}

/** Made-up words for the made-up songs of [UiFixtures]. */
object LyricsFixtures {
    private val credit = LyricsCredit("https://example.com/song", "Ada", "https://example.com/ada")
    private val unison = ProviderId("unison")
    private val texts = listOf(
        "The last bus out", "and the windows are gold", "I keep every light", "that I couldn’t hold",
        "Stay on the water", "stay on the line", "the city is singing", "and I’m nearly home",
        "Count every lamp", "till the morning comes", "hold on to the rail", "hold on to me",
    )

    /** One line every five seconds from 0:50, so 1:00 is the third line's. */
    val lines = Lyrics(unison, "Unison", LyricsTiming.LINES, texts.mapIndexed { index, text -> LyricLine(text, at(index)) }, credit)

    /** The same with every word timed, a background line and a second voice. */
    val words = Lyrics(unison, "Unison", LyricsTiming.WORDS, texts.flatMapIndexed(::sung), credit)

    val plain = Lyrics(
        ProviderId("lrclib"), "LRCLIB", LyricsTiming.PLAIN, texts.map { LyricLine(it) }, LyricsCredit("https://example.com"),
    )

    private fun sung(index: Int, text: String): List<LyricLine> {
        val parts = text.split(" ")
        val words = parts.mapIndexed { place, word ->
            val start = at(index) + 0.5.seconds * place
            LyricWord(if (place < parts.lastIndex) "$word " else word, start, start + 0.5.seconds)
        }
        val line = LyricLine(text, at(index), at(index) + 4.seconds, words, isOtherVoice = index % 4 == 3)
        if (index != 2) return listOf(line)
        return listOf(line, LyricLine("(every light)", at(2) + 1.seconds, at(2) + 3.seconds, isBackground = true))
    }

    private fun at(index: Int) = 50.seconds + 5.seconds * index
}
