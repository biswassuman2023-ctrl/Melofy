package com.opentune.app.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation routes. Add arguments as constructor parameters when a route needs them. */
@Serializable
data object HomeRoute

@Serializable
data object SearchRoute

@Serializable
data object LibraryRoute

/** Pages of the Library: they keep the dock, and Library stays the chosen tab. */
@Serializable
data object FavouritesRoute

/** [id] is a `PlaylistId`'s value; `PlaylistViewModel` reads it by this name. */
@Serializable
data class PlaylistRoute(val id: String)

@Serializable
data object RecentlyPlayedRoute

/** Settings, opened from Home (or from Search when its source is off). Not a tab: no dock. */
@Serializable
data object SettingsRoute

/** The typeface's licence, from Settings. */
@Serializable
data object LicenceRoute
