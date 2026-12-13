package com.opentune.app.domain.repository

import com.opentune.app.domain.model.Appearance
import com.opentune.app.domain.model.ThemeChoice
import kotlinx.coroutines.flow.Flow

/** Keeps how the user wants Melofy to look. */
interface AppearanceRepository {
    /** The saved choices, or the defaults. Emits again whenever they change. */
    val appearance: Flow<Appearance>

    suspend fun setTheme(theme: ThemeChoice)

    suspend fun setSolidPanels(enabled: Boolean)

    suspend fun setLessMotion(enabled: Boolean)
}
