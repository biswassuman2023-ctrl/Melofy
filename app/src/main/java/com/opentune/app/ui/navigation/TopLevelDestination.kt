package com.opentune.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.opentune.app.R

/** The tabs, in display order. Search is not one of them: it has a round button of its own beside them. */
enum class TopLevelDestination(
    val route: Any,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val chosenIconRes: Int,
    @param:StringRes val labelRes: Int,
) {
    HOME(HomeRoute, R.drawable.ic_home, R.drawable.ic_home_filled, R.string.destination_home),
    LIBRARY(LibraryRoute, R.drawable.ic_library_music, R.drawable.ic_library_music_filled, R.string.destination_library),
    SETTINGS(SettingsRoute, R.drawable.ic_settings, R.drawable.ic_settings_filled, R.string.destination_settings),
}
