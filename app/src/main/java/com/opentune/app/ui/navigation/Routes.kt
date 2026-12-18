package com.opentune.app.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation routes. Add arguments as constructor parameters when a route needs them. */
@Serializable
data object HomeRoute

/** Search: not a tab, but the round button beside them, with a back stack of its own. */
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

@Serializable
data object DownloadsRoute

/** Settings, a tab since Phase 8. What it opens has no dock. */
@Serializable
data object SettingsRoute

/** One part of Settings; [section] is a `SettingsSection`'s name. */
@Serializable
data class SettingsSectionRoute(val section: String)

/** The user's own music server, from Settings' music sources. */
@Serializable
data object MusicServerRoute

/** The typeface's licence, from Settings. */
@Serializable
data object LicenceRoute
