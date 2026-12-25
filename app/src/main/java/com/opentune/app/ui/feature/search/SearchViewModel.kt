package com.opentune.app.ui.feature.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SearchType
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.CatalogRepository
import com.opentune.app.domain.repository.SearchHistoryRepository
import com.opentune.app.domain.repository.SearchedSongsRepository
import com.opentune.app.playback.controller.PlaybackController
import com.opentune.app.ui.feature.player.PlaybackOrigins
import com.opentune.app.ui.feature.player.PlayingFrom
import com.opentune.app.ui.light.CoverLightSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Search, for the whole app: it belongs to the activity, so its words and results are still there
 * after visiting another tab. The words also outlive the app's process.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val catalog: CatalogRepository,
    private val history: SearchHistoryRepository,
    private val player: PlaybackController,
    private val saved: SavedStateHandle,
    private val covers: CoverLightSource,
    private val picked: SearchedSongsRepository,
    private val origins: PlaybackOrigins = PlaybackOrigins(),
) : ViewModel() {

    private val query = saved.getStateFlow(QUERY, "")

    /** What was last searched for; null while nothing is. */
    private val searched = saved.getStateFlow<String?>(SEARCHED, null)
    private val attempt = MutableStateFlow(0)
    private val lookedAt = MutableStateFlow<String?>(null)
    private val told = Channel<SearchMessage>(Channel.BUFFERED)
    private val fieldTold = Channel<String>(Channel.CONFLATED)
    private val typingTold = Channel<Unit>(Channel.CONFLATED)

    /**
     * Suggestions for the words typed: after two letters, and once typing pauses. The last ones
     * stay while the next are on their way, so the list doesn't blink at every letter.
     */
    private val suggestions: Flow<List<String>> = query.map { it.trim() }.distinctUntilChanged().mapLatest { words ->
        if (words.length < SUGGEST_FROM) {
            emptyList()
        } else {
            delay(SUGGEST_AFTER_MILLIS)
            catalog.searchSuggestions(words)
        }
    }.onStart { emit(emptyList()) }

    private val outcome: Flow<SearchStage?> = combine(searched, attempt) { words, _ -> words }.flatMapLatest { words ->
        val before = kept
        when {
            words == null -> flowOf(null)
            before != null && before.first == words -> flowOf(before.second)
            else -> ask(words)
        }
    }

    /**
     * What every source answered to these words. Nobody listens while Melofy is in the background, and
     * coming back must not ask again: the list would change, or be lost without a connection. An answer
     * with something missing isn't kept, since it may be better by then.
     */
    private var kept: Pair<String, SearchStage>? = null

    private fun ask(words: String): Flow<SearchStage?> = flow {
        var stage: SearchStage = SearchStage.Loading
        emit(stage)
        catalog.search(words, SONGS).collect { search ->
            stage = stageOf(search, stage)
            emit(stage)
        }
        if ((stage as? SearchStage.Results)?.missing == false) kept = words to stage
    }

    val ui: StateFlow<SearchUiState> =
        combine(query, searched, suggestions, outcome, combine(history.recentSearches, picked.songs, ::Pair)) { words, searchedFor, suggested, found, (recent, songs) ->
            SearchUiState(
                query = words,
                stage = when {
                    searchedFor != null && words == searchedFor -> found ?: SearchStage.Loading
                    words.isBlank() -> SearchStage.Resting(recent, songs)
                    else -> SearchStage.Typing(suggested, songs.fitting(words).take(MOST_FITTING))
                },
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), SearchUiState(query.value))

    /**
     * The light of the top result's cover, for its own glass only: browsing never recolours the
     * app, which keeps the playing song's colours. The last one stays until the next is loaded.
     */
    val topLight: StateFlow<TopLight?> = combine(ui, lookedAt) { shown, front ->
        when (val stage = shown.stage) {
            is SearchStage.Results -> stage.songs.first().artwork?.url
            is SearchStage.Resting -> front.takeIf { stage.songs.isNotEmpty() }
            else -> null
        }
    }
        .distinctUntilChanged()
        .mapLatest { url -> url?.let { covers.load(it)?.let { light -> TopLight(url, light) } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), null)

    /** The cover standing in front of the songs picked before. */
    fun lookAt(coverUrl: String?) {
        lookedAt.value = coverUrl
    }

    val messages: Flow<SearchMessage> = told.receiveAsFlow()

    fun onQueryChanged(words: String) {
        saved[QUERY] = words
    }

    /** Searches for [words]: typed and sent, a suggestion, or a recent search. It becomes the newest recent search. */
    fun search(words: String = query.value) {
        val trimmed = words.trim()
        if (trimmed.isEmpty()) return
        saved[QUERY] = trimmed
        kept = null // Asked for by the user, so asked again.
        // The same words again are asked again: the sources may answer differently now.
        if (searched.value == trimmed) attempt.value++ else saved[SEARCHED] = trimmed
        viewModelScope.launch { history.record(trimmed) }
    }

    /**
     * Searches for [words] from elsewhere in the app (the player's "Search for this artist"). The
     * screen's field is told too ([fieldRequests]): it keeps its own text and would otherwise put
     * back what it held.
     */
    fun searchFor(words: String) {
        val trimmed = words.trim()
        if (trimmed.isEmpty()) return
        search(trimmed)
        fieldTold.trySend(trimmed)
    }

    /** Words the screen's field must show, sent from outside it. */
    val fieldRequests: Flow<String> get() = fieldTold.receiveAsFlow()

    /** Asks the screen to put the keyboard up in the field, as Home's way into Search does. */
    fun startTyping() {
        typingTold.trySend(Unit)
    }

    val typingRequests: Flow<Unit> get() = typingTold.receiveAsFlow()

    /** Asks every source again. */
    fun retry() {
        kept = null
        attempt.value++
    }

    /** Empties the field. The keyboard stays; the screen decides. */
    fun clear() {
        saved[QUERY] = ""
        saved[SEARCHED] = null
    }

    /** Plays [song] now, after the current one. The dock shows it, so nothing is said. */
    fun play(song: Song) = command(song, done = null) {
        player.playNow(song).also { if (it is AppResult.Success) origins.startedFrom(PlayingFrom.Search, listOf(song.id)) }
    }

    fun playNext(song: Song) = command(song, SearchMessage.PlaysNext(song.title)) { player.playNext(listOf(song)) }

    fun addToQueue(song: Song) = command(song, SearchMessage.AddedToQueue(song.title)) { player.addToQueue(listOf(song)) }

    fun removeRecent(words: String) {
        viewModelScope.launch { history.remove(words) }
    }

    fun clearRecent() {
        viewModelScope.launch {
            history.clear()
            picked.clear()
        }
    }

    fun forgetSong(song: Song) {
        viewModelScope.launch { picked.remove(song.id) }
    }

    /** Remembers a song picked from what was found. One picked before keeps its place, so it doesn't move under the finger. */
    private suspend fun remember(song: Song) {
        if ((ui.value.stage as? SearchStage.Results)?.songs?.any { it.id == song.id } == true) picked.record(song)
    }

    /** Runs [action], then says [done], or that it couldn't be done. */
    private fun command(song: Song, done: SearchMessage?, action: suspend () -> AppResult<Unit>) {
        viewModelScope.launch {
            val message = when (action()) {
                is AppResult.Success -> done.also { remember(song) }
                is AppResult.Failure -> SearchMessage.NotDone(song.title)
            }
            message?.let { told.send(it) }
        }
    }

    private companion object {
        const val QUERY = "query"
        const val SEARCHED = "searched"
        const val SUGGEST_FROM = 2
        const val MOST_FITTING = 3
        const val SUGGEST_AFTER_MILLIS = 300L
        const val STOP_AFTER_MILLIS = 5_000L
        val SONGS = setOf(SearchType.SONG)
    }
}
