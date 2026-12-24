package com.opentune.app.domain.model

import java.time.Instant

enum class SyncState {
    /** Nobody is signed in, or this version has no accounts. */
    OFF,

    /** The library is just being compared or sent. */
    RUNNING,

    /** The phone and the account hold the same. */
    SYNCED,

    /** Something waits and will be sent by itself. */
    WAITING,

    /** There is no connection; it goes on by itself once there is. */
    OFFLINE,

    /** The server or this phone couldn't do it. It is tried again later, or when the user asks. */
    PROBLEM,
}

data class SyncStatus(
    val state: SyncState = SyncState.OFF,
    /** Changes the account doesn't have yet. */
    val waiting: Int = 0,
    val lastSynced: Instant? = null,
    /** Playlists kept twice under one name when this phone and the account first met. */
    val sameName: Int = 0,
    /** Changes the server refused each time. They stay on the phone. */
    val refused: Int = 0,
    /** Another account's library is kept on this phone, out of sight. */
    val othersAside: Boolean = false,
    /** What else this phone keeps in the account; null while that isn't known. */
    val extras: SyncExtras? = null,
)

/** Two things the user may add to the library, on each phone by itself. Both are off until then. */
data class SyncExtras(val settings: Boolean = false, val history: Boolean = false)
