package com.opentune.app.ui.feature.library

import com.opentune.app.core.common.result.AppResult
import com.opentune.app.domain.model.SongDetails
import com.opentune.app.domain.model.SongId
import com.opentune.app.domain.repository.FavouritesRepository
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The star's wishes on their way to being saved (CLAUDE.md §7.2). A wish shows at once and the last
 * one wins; each belongs to the song it was made for, whatever plays by then. If it can't be saved,
 * the star shows what is saved again and [onFailed] hears which wish it was. Main thread.
 */
internal class FavouriteStar(
    private val favourites: FavouritesRepository,
    private val scope: CoroutineScope,
    private val onFailed: (on: Boolean) -> Unit,
) {
    private val wishes = MutableStateFlow<Map<SongId, Wish>>(emptyMap())

    /** Waits for the saved state, so it says nothing until that is known. */
    fun shown(songId: SongId): Flow<Boolean> =
        combine(favourites.isFavourite(songId), wishes.map { it[songId] }.distinctUntilChanged()) { saved, wish -> wish?.on ?: saved }
            .distinctUntilChanged()

    fun wish(song: SongDetails, on: Boolean) {
        val saving = song.id in wishes.value
        wishes.update { it + (song.id to Wish(song, on)) }
        if (!saving) scope.launch { save(song.id) } // a save under way picks the newest wish up itself
    }

    private suspend fun save(id: SongId) {
        while (true) {
            val wish = wishes.value[id] ?: return
            // A tap just before leaving the app is still saved.
            val result = withContext(NonCancellable) { if (wish.on) favourites.add(wish.song) else favourites.remove(id) }
            if (wishes.value[id] !== wish) continue // tapped again meanwhile
            if (result is AppResult.Failure) {
                onFailed(wish.on)
            } else {
                // The wish covers the moment until the saved state has caught up.
                withTimeoutOrNull(CATCH_UP) { favourites.isFavourite(id).firstOrNull { it == wish.on } }
                if (wishes.value[id] !== wish) continue
            }
            wishes.update { it - id }
            return
        }
    }

    private class Wish(val song: SongDetails, val on: Boolean)

    private companion object {
        val CATCH_UP = 2.seconds
    }
}
