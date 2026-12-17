package com.opentune.app.domain.repository

import com.opentune.app.domain.model.Appearance
import kotlinx.coroutines.flow.Flow

/** Keeps how the user wants Melofy to look. */
interface AppearanceRepository {
    /** The saved choices, or the defaults. Emits again whenever they change. */
    val appearance: Flow<Appearance>

    /** Saves what [change] makes of the saved look, as one step. A new choice only needs a field in [Appearance]. */
    suspend fun update(change: (Appearance) -> Appearance)
}
