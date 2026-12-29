package com.opentune.app.domain.repository

import com.opentune.app.domain.model.UpdateState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Newer versions of Melofy itself: looking for them, fetching them, and handing them to Android's installer. */
interface AppUpdateRepository {
    val state: StateFlow<UpdateState>

    /** Whether Melofy may look by itself. */
    val looksByItself: Flow<Boolean>
    suspend fun setLooksByItself(enabled: Boolean)

    /**
     * Looks for a newer version: at once when the user [asked], else at most once a day and only if
     * it may. True when there is one the user should be told about now.
     */
    suspend fun check(asked: Boolean): Boolean

    /** The user doesn't want the known update now; [check] keeps quiet about it for some days. */
    suspend fun later()

    /** Fetches the known update; [state] tells how it goes. It goes on when the screen is left. */
    fun download()

    /** Whether the user has let Melofy install apps. If not, Android asks for it at the first [install]. */
    fun mayInstall(): Boolean

    /** Hands the fetched update to Android, which asks the user to confirm. */
    suspend fun install()
}
