package com.opentune.app.domain.model

import java.time.Instant

/** The user's Melofy account. [id] never changes; the rest is what Google told the server, if it did. */
data class MelofyAccount(
    val id: String,
    val name: String? = null,
    val email: String? = null,
    val pictureUrl: String? = null,
    val since: Instant? = null,
)

sealed interface AccountState {
    /** This build has no accounts. */
    data object NotSetUp : AccountState

    /** The saved sign-in is still being read. */
    data object Loading : AccountState

    /** [ended]: the server no longer takes the sign-in there was. */
    data class SignedOut(val ended: Boolean = false) : AccountState

    /** [confirmed]: the server has said so since Melofy was started. Without a connection it can't. */
    data class SignedIn(val account: MelofyAccount, val confirmed: Boolean) : AccountState
}

/** Google's word on who the user is, to be checked by the server, and the secret that ties it to this one request. */
class GoogleIdentity(val idToken: String, val nonce: String) {
    override fun toString() = "GoogleIdentity(hidden)"
}

enum class AccountProblem {
    OFFLINE,

    /** Too many attempts. */
    BUSY,

    /** The server didn't accept Google's word, or takes no new accounts. */
    REFUSED,

    /** The server answered, but not with anything of use. */
    SERVICE,

    /** The sign-in couldn't be kept safely on this phone. */
    NOT_SAVED,

    /** The sign-in is no longer valid. */
    ENDED,

    /** The account is still there. */
    NOT_DELETED,

    /** The answer was lost: the account may be gone or not. */
    UNSURE_DELETED,
}
