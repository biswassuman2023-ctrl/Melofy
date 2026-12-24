package com.opentune.app.domain.repository

import com.opentune.app.domain.model.SyncStatus
import kotlinx.coroutines.flow.StateFlow

/**
 * Keeps the favourites and playlists here and in the user's account the same. Nothing waits for it:
 * the library on the phone is the library, with or without an account or a connection.
 */
interface LibrarySync {
    val status: StateFlow<SyncStatus>

    /** Starts watching for sign-ins and changes. Safe to call twice. */
    fun start()

    /** Saves what waits and asks the account for news now. */
    fun syncNow()

    /** The same because the user asked, so what the server refused is sent once more too. */
    fun tryAgain()

    /** Whether this phone's settings (those about the user, not the phone) are kept in the account that is signed in. */
    fun keepSettings(on: Boolean)

    /** The same for what is played here. Turning it off leaves what the account has. */
    fun keepHistory(on: Boolean)
}
