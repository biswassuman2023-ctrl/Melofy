package com.opentune.app.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation routes. Add arguments as constructor parameters when a route needs them. */
@Serializable
data object HomeRoute

/** Search, a tab. */
@Serializable
data object SearchRoute

/** Explore: moods, genres, new releases and mixes from the catalogue. */
@Serializable
data object ExploreRoute

/**
 * One mood or genre's shelves of playlists. [providerId], [id] and [params] are the catalogue's own,
 * passed back to it unchanged; [title] is what the tile said, shown while the page loads.
 */
@Serializable
data class MoodRoute(val providerId: String, val id: String, val params: String?, val title: String)

/** An album or playlist from the catalogue, with its songs. */
@Serializable
data class CollectionRoute(val providerId: String, val id: String, val params: String?, val title: String)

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

/** Whether an imported playlist changed where it came from; [name] is shown at once. */
@Serializable
data class PlaylistRefreshRoute(val id: String, val name: String)

/** The music on the user's own server, from the Library. */
@Serializable
data object ServerLibraryRoute

/** An artist or album there; [ServerAlbumRoute.id] is the server's own, and the name is shown while the page loads. */
@Serializable
data class ServerArtistRoute(val id: String, val name: String)

@Serializable
data class ServerAlbumRoute(val id: String, val title: String)

/** A playlist from its link, copied into the Library. */
@Serializable
data object ImportPlaylistRoute

/** Settings, the last tab. The pages it opens have no dock. */
@Serializable
data object SettingsRoute

/** One part of Settings; [section] is a `SettingsSection`'s name. */
@Serializable
data class SettingsSectionRoute(val section: String)

/** The user's own music server, from Settings' music sources. */
@Serializable
data object MusicServerRoute

/** What others made and Melofy uses, from About. */
@Serializable
data object LicencesRoute

/** The licence of one of them; [part] is an `OpenSourcePart`'s id. */
@Serializable
data class LicenceTextRoute(val part: String)
