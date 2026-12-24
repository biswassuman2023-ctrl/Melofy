package com.opentune.app.ui.feature.account

import android.app.Activity
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opentune.app.domain.model.AccountProblem
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.SyncStatus
import com.opentune.app.domain.repository.AccountRepository
import com.opentune.app.domain.repository.LibrarySync
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What is being waited for; until then nothing else can be pressed. */
enum class AccountTask { SIGNING_IN, SIGNING_OUT, DELETING }

/** Something to tell the user, until they do something else. */
enum class AccountNote {
    OFFLINE, BUSY, REFUSED, SERVICE, NOT_SAVED, ENDED, NOT_DELETED, UNSURE_DELETED,
    NO_PLAY_SERVICES, NO_GOOGLE_ACCOUNT, GOOGLE_FAILED,

    /** The only good news: the account is gone. */
    DELETED,
}

@Immutable
data class AccountUi(
    val state: AccountState = AccountState.Loading,
    val task: AccountTask? = null,
    val note: AccountNote? = null,
    /** How far the library and the account are the same. */
    val sync: SyncStatus = SyncStatus(),
)

/** The account in "Your Melofy". Who the user is, and whether their library is saved to it. */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val accounts: AccountRepository,
    private val google: GoogleSignIn,
    private val sync: LibrarySync,
) : ViewModel() {

    private val task = MutableStateFlow<AccountTask?>(null)
    private val note = MutableStateFlow<AccountNote?>(null)

    val ui: StateFlow<AccountUi> = combine(accounts.state, task, note, sync.status, ::AccountUi)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), AccountUi(accounts.state.value))

    /** The panel was opened. Being offline is no news here: the account then says so itself. */
    fun opened() {
        if (task.value != null) return
        note.value = null
        viewModelScope.launch { accounts.check() }
        sync.syncNow()
    }

    fun syncNow() = sync.tryAgain()

    fun keepSettings(on: Boolean) = sync.keepSettings(on)

    fun keepHistory(on: Boolean) = sync.keepHistory(on)

    /** Signs in, or changes to another account: the one signed in stays until the new one is. */
    fun signIn(activity: Activity) = run(AccountTask.SIGNING_IN) {
        when (val answer = google.ask(activity)) {
            is GoogleAnswer.Chosen -> accounts.signIn(answer.identity)?.toNote()
            GoogleAnswer.Cancelled -> null
            GoogleAnswer.NotOnThisPhone -> AccountNote.NO_PLAY_SERVICES
            GoogleAnswer.NoAccount -> AccountNote.NO_GOOGLE_ACCOUNT
            GoogleAnswer.Failed -> AccountNote.GOOGLE_FAILED
        }
    }

    fun signOut() = run(AccountTask.SIGNING_OUT) {
        accounts.signOut()
        google.forget()
        null
    }

    fun deleteAccount() = run(AccountTask.DELETING) {
        val problem = accounts.deleteAccount()
        if (problem == null) google.forget()
        problem?.toNote() ?: AccountNote.DELETED
    }

    private fun run(what: AccountTask, block: suspend () -> AccountNote?) {
        if (!task.compareAndSet(null, what)) return
        note.value = null
        viewModelScope.launch {
            try {
                note.value = block()
            } finally {
                task.value = null
            }
        }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}

private fun AccountProblem.toNote() = when (this) {
    AccountProblem.OFFLINE -> AccountNote.OFFLINE
    AccountProblem.BUSY -> AccountNote.BUSY
    AccountProblem.REFUSED -> AccountNote.REFUSED
    AccountProblem.SERVICE -> AccountNote.SERVICE
    AccountProblem.NOT_SAVED -> AccountNote.NOT_SAVED
    AccountProblem.ENDED -> AccountNote.ENDED
    AccountProblem.NOT_DELETED -> AccountNote.NOT_DELETED
    AccountProblem.UNSURE_DELETED -> AccountNote.UNSURE_DELETED
}
