package com.opentune.app.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * The check, once per start, for a library brought back by Android's backup. Until it has ended the
 * library may still be about to appear, so nobody should be told that it is empty.
 */
interface LibraryRestore {

    /** False until the check has ended, however it ended. */
    val checked: StateFlow<Boolean>

    /** A backup that couldn't be brought back and that the user hasn't been told about yet. */
    val problem: Flow<RestoreProblem?>

    /** Starts the check if nothing has yet. Safe to call again. */
    fun start()

    /** The user has been told about the [problem]. */
    suspend fun problemTold()
}

enum class RestoreProblem {
    /** The file can't be read as a library. */
    DAMAGED,

    /** It was written by a newer Melofy. */
    NEWER,
}
