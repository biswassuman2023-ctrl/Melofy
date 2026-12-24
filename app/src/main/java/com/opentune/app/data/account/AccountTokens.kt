package com.opentune.app.data.account

/** Lends the signed-in account's token to what asks the server in its name. */
internal fun interface AccountTokens {
    /**
     * A token that is good for [owner], and for nobody else: a denial once somebody else, or nobody,
     * is signed in. [renewed] when the server has just refused the last one.
     */
    suspend fun token(owner: String, renewed: Boolean): Reply<String>
}
