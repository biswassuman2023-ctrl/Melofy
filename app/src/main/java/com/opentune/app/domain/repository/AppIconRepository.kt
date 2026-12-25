package com.opentune.app.domain.repository

import com.opentune.app.domain.model.AppIcon
import kotlinx.coroutines.flow.StateFlow

/** Which icon the home screen shows for Melofy. */
interface AppIconRepository {
    /** The icon chosen. */
    val icon: StateFlow<AppIcon>

    /** Chooses [icon]. The home screen shows it once Melofy is left ([onLeft]). */
    fun choose(icon: AppIcon)

    /** Melofy isn't on screen any more: now the phone is asked to show the icon chosen. */
    fun onLeft()
}
