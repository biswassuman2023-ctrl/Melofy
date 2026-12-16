package com.opentune.app.ui.feature.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.feature.library.LibrarySongRow
import com.opentune.app.ui.feature.library.RowMenu
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.feature.library.rememberRowMenu
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** The last few songs played, as plain rows. The Library holds the rest. */
@Composable
internal fun HomeRecent(songs: List<Song>, onPlayNow: (Song) -> Unit, actions: SongListActions, modifier: Modifier = Modifier) {
    val menu = rememberRowMenu()
    Column(modifier) {
        Text(
            stringResource(R.string.library_recently_played),
            style = OpenTuneType.Section,
            color = OpenTuneTheme.colors.text,
            modifier = Modifier.padding(start = Space.ScreenEdge, end = Space.ScreenEdge, bottom = Space.Medium).semantics { heading() },
        )
        songs.forEachIndexed { index, song ->
            LibrarySongRow(song, index, songs.size, menu, onPlay = { onPlayNow(song) }, modifier = Modifier.padding(horizontal = Space.Large))
        }
    }
    RowMenu(menu, actions)
}
