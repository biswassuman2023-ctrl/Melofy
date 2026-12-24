package com.opentune.app.ui.feature.refresh

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.CannotCheck
import com.opentune.app.domain.model.PlaylistChanges
import com.opentune.app.domain.model.PlaylistCheck
import com.opentune.app.domain.model.PlaylistChoice
import com.opentune.app.domain.model.PlaylistId
import com.opentune.app.domain.repository.PlaylistRefreshRepository
import com.opentune.app.ui.navigation.PlaylistRefreshRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
sealed interface RefreshStep {
    /** [read]: songs so far. */
    data class Checking(val read: Int = 0) : RefreshStep
    data class Cannot(val why: CannotCheck) : RefreshStep
    data class Found(
        val changes: PlaylistChanges,
        val choice: PlaylistChoice = PlaylistChoice(),
        val applying: Boolean = false,
        /** The last try to change the playlist failed; nothing was changed. */
        val failed: Boolean = false,
    ) : RefreshStep {
        /** Whether pressing the button would change anything. */
        val changesSomething: Boolean
            get() = (choice.add && changes.addedCount > 0) || (choice.remove && changes.goneCount > 0) || (choice.reorder && changes.reordered)
    }
    data object Done : RefreshStep
}

/** Checks one imported playlist, because the user opened its page. Leaving the page stops the check. */
@HiltViewModel
class RefreshViewModel @Inject constructor(saved: SavedStateHandle, private val refresh: PlaylistRefreshRepository) : ViewModel() {
    private val playlist = PlaylistId(saved.toRoute<PlaylistRefreshRoute>().id)
    val name: String = saved.toRoute<PlaylistRefreshRoute>().name

    private val mutableStep = MutableStateFlow<RefreshStep>(RefreshStep.Checking())
    val step: StateFlow<RefreshStep> = mutableStep.asStateFlow()
    private var job: Job? = null

    init {
        check()
    }

    fun check() {
        if (job?.isActive == true) return
        mutableStep.value = RefreshStep.Checking()
        job = viewModelScope.launch {
            mutableStep.value = when (val answer = refresh.check(playlist) { mutableStep.value = RefreshStep.Checking(it) }) {
                is PlaylistCheck.Cannot -> RefreshStep.Cannot(answer.why)
                is PlaylistCheck.Found -> RefreshStep.Found(answer.changes)
            }
        }
    }

    fun choose(choice: PlaylistChoice) = mutableStep.update { if (it is RefreshStep.Found && !it.applying) it.copy(choice = choice) else it }

    fun apply() {
        val found = mutableStep.value as? RefreshStep.Found ?: return
        if (found.applying || !found.changesSomething) return
        mutableStep.value = found.copy(applying = true, failed = false)
        viewModelScope.launch {
            mutableStep.value = when (refresh.apply(found.changes.token, found.choice)) {
                is AppResult.Success -> RefreshStep.Done
                is AppResult.Failure -> found.copy(failed = true)
            }
        }
    }
}
