package com.opentune.app.ui.feature.library

import android.content.res.Resources
import com.opentune.app.R
import com.opentune.app.domain.repository.RestoreProblem

/** Something about the library that the user is told once. [undo], if there is one, takes it back. */
class LibraryMessage(val about: About, val undo: (() -> Unit)? = null) {

    /** Whether it offers the way to the downloads. */
    val leadsToDownloads: Boolean get() = about is About.Downloading

    sealed interface About {
        data class PlaysNext(val title: String) : About
        data class AddedToQueue(val title: String) : About
        data object PlayerOutOfReach : About

        data class FavouriteAdded(val title: String) : About
        data class FavouriteRemoved(val title: String) : About
        data object FavouriteNotAdded : About
        data object FavouriteNotRemoved : About

        data class AddedToPlaylist(val title: String, val playlist: String) : About
        data class AlreadyInPlaylist(val title: String, val playlist: String) : About
        data class RemovedFromPlaylist(val title: String) : About
        data class PlaylistCreated(val name: String) : About
        data class PlaylistDeleted(val name: String) : About

        data class RemovedFromHistory(val title: String) : About

        data class Downloading(val title: String, val waitsForWifi: Boolean = false) : About
        data object NotDownloaded : About

        /** A change of the library couldn't be saved; it is as it was. */
        data object NotSaved : About

        data class NotRestored(val problem: RestoreProblem) : About
    }
}

fun LibraryMessage.text(resources: Resources): String = about.text(resources)

private fun LibraryMessage.About.text(resources: Resources): String = when (this) {
    is LibraryMessage.About.PlaysNext -> resources.getString(R.string.message_plays_next, title)
    is LibraryMessage.About.AddedToQueue -> resources.getString(R.string.message_added_to_queue, title)
    LibraryMessage.About.PlayerOutOfReach -> resources.getString(R.string.message_player_out_of_reach)
    is LibraryMessage.About.FavouriteAdded -> resources.getString(R.string.message_favourite_added, title)
    is LibraryMessage.About.FavouriteRemoved -> resources.getString(R.string.message_favourite_removed, title)
    LibraryMessage.About.FavouriteNotAdded -> resources.getString(R.string.message_favourite_not_added)
    LibraryMessage.About.FavouriteNotRemoved -> resources.getString(R.string.message_favourite_not_removed)
    is LibraryMessage.About.AddedToPlaylist -> resources.getString(R.string.message_added_to_playlist, title, playlist)
    is LibraryMessage.About.AlreadyInPlaylist -> resources.getString(R.string.message_already_in_playlist, title, playlist)
    is LibraryMessage.About.RemovedFromPlaylist -> resources.getString(R.string.message_removed_from_playlist, title)
    is LibraryMessage.About.PlaylistCreated -> resources.getString(R.string.message_playlist_created, name)
    is LibraryMessage.About.PlaylistDeleted -> resources.getString(R.string.message_playlist_deleted, name)
    is LibraryMessage.About.RemovedFromHistory -> resources.getString(R.string.message_removed_from_history, title)
    is LibraryMessage.About.Downloading ->
        resources.getString(if (waitsForWifi) R.string.message_downloads_on_wifi else R.string.message_downloading, title)
    LibraryMessage.About.NotDownloaded -> resources.getString(R.string.message_not_downloaded)
    LibraryMessage.About.NotSaved -> resources.getString(R.string.message_library_not_saved)
    is LibraryMessage.About.NotRestored -> resources.getString(
        when (problem) {
            RestoreProblem.DAMAGED -> R.string.message_library_damaged
            RestoreProblem.NEWER -> R.string.message_library_newer
        },
    )
}
