package com.opentune.app.domain.repository

import com.opentune.app.domain.model.AccountProblem
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.GoogleIdentity
import kotlinx.coroutines.flow.StateFlow

/**
 * The user's Melofy account: who they are, and nothing about their music. No favourite, playlist or
 * play is read or sent here, and nothing in Melofy needs an account. For the problems, null is success.
 */
interface AccountRepository {

    val state: StateFlow<AccountState>

    /** Signs in, making the account the first time. Someone signed in before is replaced only once this worked. */
    suspend fun signIn(google: GoogleIdentity): AccountProblem?

    /** Asks the server whether the sign-in still holds, unless it said so in the last minutes. */
    suspend fun check(): AccountProblem?

    /** Signs out on this phone at once; the server is told as soon as it can be reached. */
    suspend fun signOut()

    /** Deletes the account on the server. Success only when the server has said that it is gone. */
    suspend fun deleteAccount(): AccountProblem?
}

/** Told when an account is known to be deleted, so that what was kept for it can be let go of. */
fun interface AccountGone {
    suspend fun forget(owner: String)
}
