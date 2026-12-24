package com.opentune.app.ui.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.core.common.result.appResultOf
import com.opentune.app.domain.model.ConnectProblem
import com.opentune.app.domain.model.MusicServer
import com.opentune.app.domain.model.PlaybackSettings
import com.opentune.app.domain.model.QualityChoice
import com.opentune.app.domain.repository.MusicServerRepository
import com.opentune.app.domain.repository.PlaybackSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Whether the server that is signed in to really answers: asked when its page opens, never assumed. */
@Immutable
sealed interface ServerCheck {
    data object Asking : ServerCheck
    data object Answers : ServerCheck
    data class Fails(val problem: ConnectProblem) : ServerCheck
}

@Immutable
data class MusicServerUiState(
    /** Nothing is shown until it is known whether there is one. */
    val known: Boolean = false,
    val server: MusicServer? = null,
    val connecting: Boolean = false,
    /** Why the last try failed, until the next one. */
    val problem: ConnectProblem? = null,
    /** What the connected server said just now. */
    val check: ServerCheck = ServerCheck.Asking,
    /** How songs are asked for, because a connected server isn't lossless by itself. Null until read. */
    val quality: PlaybackSettings? = null,
)

/**
 * The user's own music server. What is typed stays on the page; only a sign-in that worked is kept.
 * The connected server is asked once when the page opens, so it is never called connected because it
 * once was.
 */
@HiltViewModel
class MusicServerViewModel @Inject constructor(
    private val servers: MusicServerRepository,
    private val settings: PlaybackSettingsRepository,
) : ViewModel() {

    private class Trying(val connecting: Boolean = false, val problem: ConnectProblem? = null)

    private val trying = MutableStateFlow(Trying())
    private val check = MutableStateFlow<ServerCheck>(ServerCheck.Asking)

    val ui: StateFlow<MusicServerUiState> =
        combine(servers.server, trying, check, settings.settings) { server, now, answer, quality ->
            MusicServerUiState(true, server, now.connecting, now.problem, answer, quality)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), MusicServerUiState())

    init {
        viewModelScope.launch { if (servers.server.first() != null) ask() }
    }

    fun connect(address: String, username: String, password: String) {
        if (trying.value.connecting) return
        trying.value = Trying(connecting = true)
        viewModelScope.launch {
            // Signing in asks the server, so a sign-in that worked is an answer.
            check.value = ServerCheck.Asking
            val problem = servers.connect(address, username, password)
            if (problem == null) check.value = ServerCheck.Answers
            trying.value = Trying(problem = problem)
        }
    }

    fun checkAgain() {
        if (check.value == ServerCheck.Asking) return
        viewModelScope.launch { ask() }
    }

    fun playLosslessOnWifi() {
        viewModelScope.launch { appResultOf { settings.update { it.copy(wifiQuality = QualityChoice.LOSSLESS) } } }
    }

    fun preferServer(prefer: Boolean) {
        viewModelScope.launch { appResultOf { settings.update { it.copy(preferOwnServer = prefer) } } }
    }

    /** The screen has asked first. */
    fun disconnect() {
        viewModelScope.launch { servers.disconnect() }
    }

    private suspend fun ask() {
        check.value = ServerCheck.Asking
        check.value = servers.check()?.let { ServerCheck.Fails(it) } ?: ServerCheck.Answers
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}
