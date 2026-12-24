package com.opentune.app.ui.feature.importing

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.LinkImport
import com.opentune.app.domain.model.LinkProblem
import com.opentune.app.domain.model.LinkStage
import com.opentune.app.domain.model.LinkTask
import com.opentune.app.domain.model.LinkWork
import com.opentune.app.domain.repository.LinkImportRepository
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverLightSource
import com.opentune.app.ui.light.coverLights
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Where the import of a playlist from its link stands. */
@Immutable
sealed interface ImportStep {
    data object Unknown : ImportStep

    /** The library couldn't be read. */
    data object Failed : ImportStep

    /** Waiting for a link. [problem] is what was wrong with the last one. */
    data class Link(val problem: LinkProblem? = null, val past: List<LinkImport> = emptyList()) : ImportStep

    data object Opening : ImportStep

    /** The playlist as far as it was read, before it is in the library. */
    data class Preview(val import: LinkImport, val work: LinkWork = LinkWork()) : ImportStep

    data class Done(val import: LinkImport) : ImportStep
}

/** [chosen] is a finished import the user opened. */
internal fun importStep(imports: List<LinkImport>, work: LinkWork, chosen: String?): ImportStep {
    val (done, unfinished) = imports.partition { it.stage == LinkStage.DONE }
    val finished = done.firstOrNull { it.id == (work.finished ?: chosen) }
    return when {
        work.task == LinkTask.OPENING -> ImportStep.Opening
        work.during == LinkTask.OPENING -> ImportStep.Link(work.problem, done)
        finished != null -> ImportStep.Done(finished)
        unfinished.isNotEmpty() -> ImportStep.Preview(unfinished.first(), work)
        else -> ImportStep.Link(work.problem, done)
    }
}

/** Belongs to the activity, so a link shared from another app reaches it wherever Melofy is. */
@HiltViewModel
class ImportViewModel @Inject constructor(
    private val imports: LinkImportRepository,
    private val saved: SavedStateHandle,
    covers: CoverLightSource,
) : ViewModel() {

    private val attempt = MutableStateFlow(0)
    private val chosen = saved.getStateFlow<String?>(CHOSEN, null)

    /** The link last asked for, to show again when something was wrong with it. */
    val link: StateFlow<String> = saved.getStateFlow(LINK, "")

    @OptIn(ExperimentalCoroutinesApi::class)
    val step: StateFlow<ImportStep> = attempt.flatMapLatest {
        combine(imports.imports, imports.work, chosen) { all, work, chosen ->
            when (all) {
                is AppResult.Failure -> ImportStep.Failed
                is AppResult.Success -> importStep(all.value, work, chosen)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), ImportStep.Unknown)

    /** The light of the playlist's own picture, while there is one on the page. */
    val light: StateFlow<CoverLight?> = step.map { it.artworkUrl }.coverLights(covers)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), null)

    fun open(text: String) {
        saved[LINK] = text.trim().take(LONGEST)
        saved[CHOSEN] = null
        imports.open(text)
    }

    fun goOn(id: String) = imports.goOn(id)

    fun save(id: String) = imports.save(id)

    fun discard(id: String) {
        viewModelScope.launch { imports.discard(id) }
        startOver()
    }

    fun show(id: String) {
        imports.clear()
        saved[CHOSEN] = id
    }

    /** Back to an empty field. */
    fun startOver() {
        saved[LINK] = ""
        saved[CHOSEN] = null
        imports.clear()
    }

    fun retry() {
        attempt.value++
    }

    private val ImportStep.artworkUrl: String?
        get() = when (this) {
            is ImportStep.Preview -> import.artworkUrl
            is ImportStep.Done -> import.artworkUrl
            else -> null
        }

    private companion object {
        const val CHOSEN = "import_chosen"
        const val LINK = "import_link"
        const val LONGEST = 4_000
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
