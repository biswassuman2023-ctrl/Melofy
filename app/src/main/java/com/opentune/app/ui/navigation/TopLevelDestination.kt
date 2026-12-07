package com.opentune.app.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.opentune.app.R

/** Destinations shown in the bottom navigation bar, in display order. */
enum class TopLevelDestination(
    val route: Any,
    @param:DrawableRes val iconRes: Int,
    @param:StringRes val labelRes: Int,
) {
    HOME(HomeRoute, R.drawable.ic_home, R.string.destination_home),
    SEARCH(SearchRoute, R.drawable.ic_search, R.string.destination_search),
    LIBRARY(LibraryRoute, R.drawable.ic_library_music, R.string.destination_library),
}
