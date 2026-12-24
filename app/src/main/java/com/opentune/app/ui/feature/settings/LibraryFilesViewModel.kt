package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.domain.model.FileOutcome
import com.opentune.app.domain.repository.LibraryCopyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What was done with a file the user chose. */
enum class CopyTask { SAVE_COPY, ADD_COPY }

@Immutable
data class LibraryFilesUi(
    val busy: Boolean = false,
    /** What came of the last file, until the next one. */
    val told: Pair<CopyTask, FileOutcome>? = null,
)

/** The library in and out of files. They are named by the address Android gives. */
@HiltViewModel
class LibraryFilesViewModel @Inject constructor(private val copies: LibraryCopyRepository) : ViewModel() {

    private val file = MutableStateFlow(LibraryFilesUi())

    val ui: StateFlow<LibraryFilesUi> = file.asStateFlow()

    fun saveCopy(address: String) = with(CopyTask.SAVE_COPY) { copies.saveTo(address) }

    fun addCopy(address: String) = with(CopyTask.ADD_COPY) { copies.bringFrom(address) }

    private fun with(task: CopyTask, work: suspend () -> FileOutcome) {
        if (file.value.busy) return
        file.value = LibraryFilesUi(busy = true)
        viewModelScope.launch { file.value = LibraryFilesUi(told = task to work()) }
    }
}
