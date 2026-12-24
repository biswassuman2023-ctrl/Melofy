package com.opentune.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.opentune.app.R

/** The tabs, in display order. Settings is not one: it opens from Your Melofy. */
enum class TopLevelDestination(
    val route: Any,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val chosenIconRes: Int,
    @param:StringRes val labelRes: Int,
) {
    HOME(HomeRoute, R.drawable.ic_home, R.drawable.ic_home_filled, R.string.destination_home),
    EXPLORE(ExploreRoute, R.drawable.ic_explore, R.drawable.ic_explore_filled, R.string.destination_explore),
    LIBRARY(LibraryRoute, R.drawable.ic_library_music, R.drawable.ic_library_music_filled, R.string.destination_library),
    SEARCH(SearchRoute, R.drawable.ic_search, R.drawable.ic_search_filled, R.string.destination_search),
}
