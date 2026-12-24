package com.opentune.app.ui.feature.importing

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.FileFilter
import com.opentune.app.domain.model.FileImport
import com.opentune.app.domain.model.FileReading
import com.opentune.app.domain.model.FileSongState
import com.opentune.app.domain.model.FileStage
import com.opentune.app.domain.model.FileTrack
import com.opentune.app.domain.model.FileWork
import com.opentune.app.domain.model.FoundSong
import com.opentune.app.domain.model.ImportStop
import com.opentune.app.domain.repository.PlaylistImportRepository
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverLightSource
import com.opentune.app.ui.light.coverLights
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a playlist is brought from. */
enum class ImportRoute { LINK, FILE }

/** Where the import from Spotify's file stands. */
@Immutable
sealed interface FileStep {
    data object Unknown : FileStep

    /** The library couldn't be read. */
    data object Failed : FileStep

    /** Waiting for a file, with the playlists of the last one and those imported before. */
    data class Files(
        val waiting: List<FileImport> = emptyList(),
        val past: List<FileImport> = emptyList(),
        val work: FileWork = FileWork(),
        val reading: Boolean = false,
        val told: FileReading? = null,
    ) : FileStep

    /** One playlist, before it is in the library. */
    data class Playlist(
        val import: FileImport,
        val work: FileWork = FileWork(),
        val tracks: List<FileTrack> = emptyList(),
        val filter: FileFilter = FileFilter.ALL,
    ) : FileStep

    /** The user says which recording an entry is. */
    data class Choosing(val import: FileImport, val track: FileTrack, val search: SongSearch = SongSearch()) : FileStep

    data class Done(val import: FileImport, val missing: List<FileTrack> = emptyList()) : FileStep
}

/** The search on the page where a recording is chosen. [songs] is null until something was asked. */
@Immutable
data class SongSearch(val running: Boolean = false, val songs: List<FoundSong>? = null, val problem: ImportStop? = null)

/** Belongs to the activity, like the import from a link, so a shared link can take its place. */
@HiltViewModel
class FileImportViewModel @Inject constructor(
    private val imports: PlaylistImportRepository,
    private val saved: SavedStateHandle,
    covers: CoverLightSource,
) : ViewModel() {

    /** What only lives as long as the page: the last file, the search, and how much of the list is loaded. */
    private data class Page(val reading: Boolean = false, val told: FileReading? = null, val search: SongSearch = SongSearch(), val limit: Int = PAGE)

    private data class Place(val id: String?, val position: Int, val filter: FileFilter)

    private val attempt = MutableStateFlow(0)
    private val page = MutableStateFlow(Page())
    private val opened = saved.getStateFlow<String?>(OPENED, null)
    private val choosing = saved.getStateFlow(CHOOSING, NOBODY)
    private val filter = saved.getStateFlow(FILTER, FileFilter.ALL)
    private var searching: Job? = null

    val route: StateFlow<ImportRoute> = saved.getStateFlow(ROUTE, ImportRoute.LINK)

    /** A finished playlist's page names only what isn't in it. */
    private val shown: Flow<FileFilter> = combine(imports.imports, opened, filter) { all, id, filter ->
        val done = (all as? AppResult.Success)?.value?.any { it.id == id && it.stage == FileStage.DONE } == true
        if (done) FileFilter.NOT_ADDED else filter
    }.distinctUntilChanged()

    /** The entries of the opened playlist, as far as the list was scrolled, and the import they belong to. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val tracks: Flow<Pair<String?, List<FileTrack>>> =
        combine(opened, shown, page.map { it.limit }.distinctUntilChanged(), ::Triple).flatMapLatest { (id, filter, limit) ->
            if (id == null) flowOf(null to emptyList()) else imports.tracks(id, filter, limit).map { id to it }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val chosen: Flow<FileTrack?> = combine(opened, choosing, ::Pair).flatMapLatest { (id, position) ->
        if (id == null || position == NOBODY) flowOf(null) else imports.track(id, position)
    }

    private val place: Flow<Place> = combine(opened, choosing, filter, ::Place)

    @OptIn(ExperimentalCoroutinesApi::class)
    val step: StateFlow<FileStep> = attempt.flatMapLatest {
        combine(imports.imports, imports.work, combine(place, page, ::Pair), tracks, chosen) { all, work, (place, page), tracks, chosen ->
            when (all) {
                is AppResult.Failure -> FileStep.Failed
                is AppResult.Success -> stepOf(all.value, work, place, page, tracks, chosen)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), FileStep.Unknown)

    /** The light of the first song found, while its playlist is on the page. */
    val light: StateFlow<CoverLight?> = step.map { it.artworkUrl }.coverLights(covers)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), null)

    private fun stepOf(all: List<FileImport>, work: FileWork, place: Place, page: Page, tracks: Pair<String?, List<FileTrack>>, chosen: FileTrack?): FileStep {
        val import = all.firstOrNull { it.id == place.id }
        val shown = tracks.second.takeIf { tracks.first == place.id }.orEmpty()
        return when {
            import == null -> {
                val (past, waiting) = all.partition { it.stage == FileStage.DONE }
                FileStep.Files(waiting, past, work, page.reading, page.told)
            }
            import.stage == FileStage.DONE -> FileStep.Done(import, shown.filter { it.state != FileSongState.ADDED && it.state != FileSongState.REPEAT })
            place.position != NOBODY && chosen?.position == place.position -> FileStep.Choosing(import, chosen, page.search)
            else -> FileStep.Playlist(import, work, shown, place.filter)
        }
    }

    fun setRoute(route: ImportRoute) {
        saved[ROUTE] = route
    }

    /** The files the user picked in Android's own file screen. One playlist in them is opened at once. */
    fun read(addresses: List<String>) {
        if (page.value.reading || addresses.isEmpty()) return
        imports.clear()
        page.update { it.copy(reading = true, told = null) }
        viewModelScope.launch {
            val reading = imports.read(addresses)
            page.update { it.copy(reading = false, told = reading) }
            reading.imports.singleOrNull()?.let(::open)
        }
    }

    fun open(id: String) {
        imports.clear()
        saved[FILTER] = FileFilter.ALL
        saved[CHOOSING] = NOBODY
        page.update { it.copy(limit = PAGE) }
        saved[OPENED] = id
    }

    /** One page back within the import; false when there is none. */
    fun back(): Boolean = when {
        choosing.value != NOBODY -> true.also { stopChoosing() }
        opened.value != null -> true.also { close() }
        else -> false
    }

    /** Back to the file, with nothing opened. What was found stays. */
    fun close() {
        stopChoosing()
        saved[OPENED] = null
        imports.clear()
        page.update { it.copy(told = null) }
    }

    fun look(id: String) = imports.look(id)

    fun pause() = imports.pause()

    fun lookAgain(id: String) = change { imports.lookAgain(id) }

    fun save(id: String) = imports.save(id)

    fun discard(id: String) {
        change { imports.discard(id) }
        close()
    }

    fun pick(id: String, position: Int, picked: Boolean) = change { imports.pick(id, position, picked) }

    fun pickAll(id: String, picked: Boolean) = change { imports.pickAll(id, picked) }

    fun show(filter: FileFilter) {
        page.update { it.copy(limit = PAGE) }
        saved[FILTER] = filter
    }

    /** The end of the list was reached. */
    fun more() = page.update { it.copy(limit = it.limit + PAGE) }

    /** Opens the page where the recording of [track] is chosen; it is searched for when nothing came up before. */
    fun startChoosing(track: FileTrack) {
        page.update { it.copy(search = SongSearch()) }
        saved[CHOOSING] = track.position
        if (track.match == null && track.choices.isEmpty()) search(track.words)
    }

    fun search(words: String) {
        if (words.isBlank()) return
        searching?.cancel()
        page.update { it.copy(search = SongSearch(running = true)) }
        searching = viewModelScope.launch {
            val found = imports.search(words.trim().take(LONGEST_WORDS))
            page.update { it.copy(search = SongSearch(songs = found.songs.takeIf { found.problem == null }, problem = found.problem)) }
        }
    }

    fun choose(id: String, position: Int, song: FoundSong) {
        change { imports.choose(id, position, song) }
        stopChoosing()
    }

    fun leaveOut(id: String, position: Int) {
        pick(id, position, picked = false)
        stopChoosing()
    }

    fun retry() {
        attempt.value++
    }

    private fun stopChoosing() {
        searching?.cancel()
        saved[CHOOSING] = NOBODY
    }

    private fun change(work: suspend () -> Unit) {
        viewModelScope.launch { work() }
    }

    private val FileStep.artworkUrl: String?
        get() = when (this) {
            is FileStep.Playlist -> import.artworkUrl
            is FileStep.Choosing -> import.artworkUrl
            is FileStep.Done -> import.artworkUrl
            else -> null
        }

    internal companion object {
        /** How many entries are loaded at a time. */
        const val PAGE = 100
        private const val NOBODY = -1
        private const val OPENED = "file_opened"
        private const val CHOOSING = "file_choosing"
        private const val FILTER = "file_filter"
        private const val ROUTE = "import_route"
        private const val LONGEST_WORDS = 200
        private const val STOP_AFTER_MILLIS = 5_000L
    }
}

/** What an entry is searched for with. */
internal val FileTrack.words: String get() = listOfNotNull(title, artist).joinToString(" ")
