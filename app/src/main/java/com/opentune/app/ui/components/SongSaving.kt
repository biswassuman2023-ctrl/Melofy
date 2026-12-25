package com.opentune.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.DownloadMark
import com.opentune.app.domain.model.DownloadOwner
import com.opentune.app.domain.model.ListDownload
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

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

    /** Whether the song is on the phone, or could be. */
    fun download(songId: SongId): Flow<DownloadMark> = flowOf(DownloadMark.IMPOSSIBLE)

    fun keepDownload(song: SongDetails) = Unit

    fun removeDownload(song: SongDetails) = Unit

    /** The favourites or a playlist, as one thing to keep. */
    fun listDownload(owner: DownloadOwner): Flow<ListDownload> = flowOf(ListDownload())

    fun keepList(owner: DownloadOwner) = Unit

    fun releaseList(owner: DownloadOwner) = Unit
}

/** The song's own state, never another's: null until it is known. */
@Composable
fun SongSaving.rememberFavourite(songId: SongId): Boolean? = key(this, songId) {
    val flow = remember { favourite(songId) }
    val favourite: Boolean? by flow.collectAsStateWithLifecycle<Boolean?>(null)
    favourite
}

/** What its menu offers; nothing when no source of it allows keeping it. */
@Composable
private fun SongSaving.downloadAction(song: SongDetails): SongAction? = key(this, song.id) {
    val flow = remember { download(song.id) }
    val mark: DownloadMark? by flow.collectAsStateWithLifecycle<DownloadMark?>(null)
    when (mark) {
        null -> SongAction(R.drawable.ic_download, stringResource(R.string.song_menu_download), ActionPlace.QUICK, stringResource(R.string.song_tile_download), ready = false) { }
        DownloadMark.IMPOSSIBLE -> null
        DownloadMark.POSSIBLE -> SongAction(R.drawable.ic_download, stringResource(R.string.song_menu_download), ActionPlace.QUICK, stringResource(R.string.song_tile_download)) { keepDownload(song) }
        DownloadMark.FAILED -> SongAction(R.drawable.ic_download, stringResource(R.string.song_menu_download_again), ActionPlace.QUICK, stringResource(R.string.song_tile_again)) { keepDownload(song) }
        DownloadMark.WAITING -> SongAction(R.drawable.ic_close, stringResource(R.string.song_menu_cancel_download), ActionPlace.QUICK, stringResource(R.string.song_tile_cancel)) { removeDownload(song) }
        DownloadMark.DONE -> SongAction(
            R.drawable.ic_downloaded,
            stringResource(R.string.song_menu_remove_download),
            ActionPlace.PLAY,
            short = stringResource(R.string.song_menu_saved),
            note = stringResource(R.string.song_menu_saved_delete),
        ) { removeDownload(song) }
    }
}

/** A song's menu items for keeping it. What Melofy is still reading keeps its place meanwhile. */
@Composable
fun SongSaving.menuActions(song: SongDetails): List<SongAction> {
    val favourite = rememberFavourite(song.id)
    return listOfNotNull(
        when (favourite) {
            true -> SongAction(R.drawable.ic_star_filled, stringResource(R.string.song_menu_remove_favourite), ActionPlace.QUICK, stringResource(R.string.song_tile_favourite)) { removeFromFavourites(song) }
            false -> SongAction(R.drawable.ic_star, stringResource(R.string.song_menu_add_favourite), ActionPlace.QUICK, stringResource(R.string.song_tile_favourite)) { addToFavourites(song) }
            null -> SongAction(R.drawable.ic_star, stringResource(R.string.song_menu_add_favourite), ActionPlace.QUICK, stringResource(R.string.song_tile_favourite), ready = false) { }
        },
        SongAction(R.drawable.ic_playlist_add, stringResource(R.string.song_menu_add_to_playlist), ActionPlace.QUICK, stringResource(R.string.song_tile_playlist)) { choosePlaylist(song) },
        downloadAction(song),
    )
}
