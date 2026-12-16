package com.opentune.app.testing

import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.components.SongSaving
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.mapNotNull

/** Remembers what is asked of it. [known] holds each song's state; a song not in it isn't known yet. */
class FakeSongSaving(vararg known: Pair<String, Boolean>) : SongSaving {
    val known = MutableStateFlow(mapOf(*known))
    val done = mutableListOf<String>()

    override fun favourite(songId: SongId): Flow<Boolean> = known.mapNotNull { it[songId.value] }

    override fun star(song: SongDetails, on: Boolean) {
        done += "star ${song.id} $on"
        known.value += song.id.value to on
    }

    override fun addToFavourites(song: SongDetails) {
        done += "favourite ${song.id}"
    }

    override fun removeFromFavourites(song: SongDetails) {
        done += "unfavourite ${song.id}"
    }

    override fun choosePlaylist(song: SongDetails) {
        done += "choose ${song.id}"
    }
}
