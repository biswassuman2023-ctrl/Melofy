package com.opentune.app.testing

import android.app.Activity
import com.opentune.app.domain.model.AccountProblem
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.GoogleIdentity
import com.opentune.app.domain.model.MelofyAccount
import com.opentune.app.domain.repository.AccountRepository
import com.opentune.app.ui.feature.account.GoogleAnswer
import com.opentune.app.ui.feature.account.GoogleSignIn
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** Accounts without a server. [problem] is what the next questions run into; [wait] holds them up. */
class FakeAccounts(start: AccountState = AccountState.NotSetUp) : AccountRepository {
    override val state = MutableStateFlow(start)
    @Volatile var problem: AccountProblem? = null
    @Volatile var wait: CompletableDeferred<Unit>? = null
    @Volatile var next: MelofyAccount = SAM
    val asked = CopyOnWriteArrayList<String>()

    override suspend fun signIn(google: GoogleIdentity) = ask("sign in ${google.idToken}") { state.value = AccountState.SignedIn(next, true) }
    override suspend fun check() = ask("check") { }
    override suspend fun signOut() { ask("sign out") { state.value = AccountState.SignedOut() } }
    override suspend fun deleteAccount() = ask("delete") { state.value = AccountState.SignedOut() }

    private suspend fun ask(what: String, done: () -> Unit): AccountProblem? {
        asked += what
        wait?.await()
        if (problem == null) done()
        return problem
    }

    companion object {
        val SAM = MelofyAccount("a", "Sam Rivera", "sam@melofy.test", null, Instant.parse("2026-12-24T10:00:00Z"))
        val ROBIN = MelofyAccount("b", null, "robin@melofy.test")
    }
}

/** Google's sheet, answered by the test. */
class FakeGoogleSignIn : GoogleSignIn {
    @Volatile var answer: GoogleAnswer = GoogleAnswer.Chosen(GoogleIdentity("google-token", "nonce"))
    @Volatile var forgotten = 0

    override suspend fun ask(activity: Activity) = answer
    override suspend fun forget() { forgotten++ }
}
