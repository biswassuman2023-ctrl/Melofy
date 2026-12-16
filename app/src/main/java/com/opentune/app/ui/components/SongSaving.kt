package com.opentune.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import kotlinx.coroutines.flow.Flow

/** Keeping songs, as the player, Search and the Library offer it. */
@Stable
interface SongSaving {

    /** Whether the song is a favourite, as the screen should show it. Says nothing until that is known. */
    fun favourite(songId: SongId): Flow<Boolean>

    /** The star: the last wish wins, and only a failure is told. */
    fun star(song: SongDetails, on: Boolean)

    /** From a menu, where nothing on screen would show it: the user is told, and can undo a removal. */
    fun addToFavourites(song: SongDetails)

    fun removeFromFavourites(song: SongDetails)

    /** Asks which playlist the song should go in. */
    fun choosePlaylist(song: SongDetails)
}

/** The song's own state, never another's: null until it is known. */
@Composable
fun SongSaving.rememberFavourite(songId: SongId): Boolean? = key(this, songId) {
    val flow = remember { favourite(songId) }
    val favourite: Boolean? by flow.collectAsStateWithLifecycle<Boolean?>(null)
    favourite
}

/** A song's menu items for keeping it. The favourite item waits until Melofy knows which of the two it is. */
@Composable
fun SongSaving.menuActions(song: SongDetails): List<SongAction> {
    val favourite = rememberFavourite(song.id)
    return listOfNotNull(
        when (favourite) {
            true -> SongAction(R.drawable.ic_star_filled, stringResource(R.string.song_menu_remove_favourite)) { removeFromFavourites(song) }
            false -> SongAction(R.drawable.ic_star, stringResource(R.string.song_menu_add_favourite)) { addToFavourites(song) }
            null -> null
        },
        SongAction(R.drawable.ic_playlist_add, stringResource(R.string.song_menu_add_to_playlist)) { choosePlaylist(song) },
    )
}
