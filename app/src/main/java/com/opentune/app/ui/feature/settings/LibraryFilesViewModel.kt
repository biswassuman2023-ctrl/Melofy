package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.getOrNull
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.model.ImportWork
import com.opentune.app.domain.model.PlaylistImport
import com.opentune.app.domain.repository.LibraryCopyRepository
import com.opentune.app.domain.repository.PlaylistImportRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What was done with a file the user chose. */
enum class FileTask { SAVE_COPY, ADD_COPY, SPOTIFY }

@Immutable
data class LibraryFilesUi(
    val imports: List<PlaylistImport> = emptyList(),
    val work: ImportWork = ImportWork(),
    val busy: Boolean = false,
    /** What came of the last file, until the next one. */
    val told: Pair<FileTask, FileOutcome>? = null,
)

/** The library in and out of files, and playlists from Spotify's. Files are named by the address Android gives. */
@HiltViewModel
class LibraryFilesViewModel @Inject constructor(
    private val copies: LibraryCopyRepository,
    private val playlists: PlaylistImportRepository,
) : ViewModel() {

    private val file = MutableStateFlow(LibraryFilesUi())

    val ui: StateFlow<LibraryFilesUi> =
        combine(file, playlists.imports, playlists.work) { file, read, work -> file.copy(imports = read.getOrNull().orEmpty(), work = work) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), LibraryFilesUi())

    fun saveCopy(address: String) = with(FileTask.SAVE_COPY) { copies.saveTo(address) }

    fun addCopy(address: String) = with(FileTask.ADD_COPY) { copies.bringFrom(address) }

    fun readSpotify(address: String) = with(FileTask.SPOTIFY) { playlists.read(address) }

    fun start(id: String) = playlists.start(id)

    fun stop() = playlists.stop()

    fun lookAgain(id: String) {
        viewModelScope.launch { playlists.lookAgain(id) }
    }

    fun discard(id: String) {
        viewModelScope.launch { playlists.discard(id) }
    }

    private fun with(task: FileTask, work: suspend () -> FileOutcome) {
        if (file.value.busy) return
        file.value = LibraryFilesUi(busy = true)
        viewModelScope.launch { file.value = LibraryFilesUi(told = task to work()) }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
