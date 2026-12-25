package com.opentune.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.opentune.app.R

/** The tabs, in display order. One icon each, chosen or not: the dock shows which with light, not with another drawing. */
enum class TopLevelDestination(
    val route: Any,
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val labelRes: Int,
) {
    HOME(HomeRoute, R.drawable.ic_tab_home, R.string.destination_home),
    EXPLORE(ExploreRoute, R.drawable.ic_tab_explore, R.string.destination_explore),
    LIBRARY(LibraryRoute, R.drawable.ic_tab_library, R.string.destination_library),
    SEARCH(SearchRoute, R.drawable.ic_tab_search, R.string.destination_search),
    SETTINGS(SettingsRoute, R.drawable.ic_tab_settings, R.string.destination_settings),
}
