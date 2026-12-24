package com.opentune.app.ui.feature.player

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.SongId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where the songs playing were started from, as the player's top line names it. */
@Immutable
sealed interface PlayingFrom {
    data object Home : PlayingFrom

    data object Search : PlayingFrom

    data object Favourites : PlayingFrom

    data object RecentlyPlayed : PlayingFrom

    data object Downloads : PlayingFrom

    data object Explore : PlayingFrom

    data object MusicServer : PlayingFrom

    data class Playlist(val name: String) : PlayingFrom
}

/**
 * Where the queue was last started from, and with which songs. It is kept only while the app runs:
 * a queue restored after a restart, or a song that came some other way, has no known place, and
 * the player names none.
 */
@Singleton
class PlaybackOrigins @Inject constructor() {
    private val started = MutableStateFlow<Started?>(null)

    val origin: StateFlow<Started?> = started.asStateFlow()

    /** [songs] were put in the queue from [from]. */
    fun startedFrom(from: PlayingFrom, songs: Collection<SongId>) {
        started.value = Started(from, songs.toSet())
    }

    /** The place [song] was started from, if it is one of the songs last started. */
    fun placeOf(song: SongId?, origin: Started? = started.value): PlayingFrom? =
        origin?.takeIf { song != null && song in it.songs }?.from

    data class Started(val from: PlayingFrom, val songs: Set<SongId>)
}
