package com.opentune.app.ui.feature.home

import androidx.compose.runtime.Immutable
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.feature.library.SongListActions

/** What Home can be asked to do. */
@Immutable
class HomeActions(
    /** The carousel's songs from [Song]: in order, or shuffled with it first. */
    val onStartFrom: (List<Song>, Song, Boolean) -> Unit,
    /** A song of Recently played, after the one playing. */
    val onPlayNow: (Song) -> Unit,
    val onPlayAll: (List<Song>) -> Unit,
    /** The whole of Recently played, in the Library. */
    val onSeeAll: () -> Unit,
    /** Search, when there is nothing here yet. */
    val onFindSong: () -> Unit,
    val onRetry: () -> Unit = {},
    val onCardShown: (String?) -> Unit = {},
    val onLibrary: () -> Unit = {},
    val onLibraryFiles: () -> Unit = {},
    val onSettings: () -> Unit = {},
    /** The music sources' settings, when none is turned on. */
    val onSources: () -> Unit = {},
    /** Null only where no song is shown (previews). */
    val songs: SongListActions? = null,
)

/** Where Home's buttons lead, outside Home, and what plays its songs. */
@Immutable
class HomeLinks(
    val onFindSong: () -> Unit,
    val onRecentlyPlayed: () -> Unit,
    val onLibraryFiles: () -> Unit,
    val onLibrary: () -> Unit,
    val onSettings: () -> Unit,
    val onSources: () -> Unit,
    val onStartFrom: (List<Song>, Song, Boolean) -> Unit,
    val onPlayNow: (Song) -> Unit,
    val onPlayAll: (List<Song>) -> Unit,
    val songs: SongListActions,
)
