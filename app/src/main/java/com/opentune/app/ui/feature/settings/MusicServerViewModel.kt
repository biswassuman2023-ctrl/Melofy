package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.repository.MusicServerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class MusicServerUiState(
    /** Nothing is shown until it is known whether there is one. */
    val known: Boolean = false,
    val server: MusicServer? = null,
    val connecting: Boolean = false,
    /** Why the last try failed, until the next one. */
    val problem: ConnectProblem? = null,
)

/** The user's own music server. What is typed stays on the page; only a sign-in that worked is kept. */
@HiltViewModel
class MusicServerViewModel @Inject constructor(private val servers: MusicServerRepository) : ViewModel() {

    private class Trying(val connecting: Boolean = false, val problem: ConnectProblem? = null)

    private val trying = MutableStateFlow(Trying())

    val ui: StateFlow<MusicServerUiState> =
        combine(servers.server, trying) { server, now -> MusicServerUiState(true, server, now.connecting, now.problem) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), MusicServerUiState())

    fun connect(address: String, username: String, password: String) {
        if (trying.value.connecting) return
        trying.value = Trying(connecting = true)
        viewModelScope.launch { trying.value = Trying(problem = servers.connect(address, username, password)) }
    }

    /** The screen has asked first. */
    fun disconnect() {
        viewModelScope.launch { servers.disconnect() }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
