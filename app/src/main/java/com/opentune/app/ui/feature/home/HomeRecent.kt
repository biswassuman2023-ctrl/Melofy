package com.opentune.app.ui.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.feature.library.LibrarySongRow
import com.opentune.app.ui.feature.library.RowMenuState
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * Songs as plain rows under their heading [title]: the last ones played, whose heading leads to all
 * of them in the Library ([onSeeAll]), or more to discover, whose heading leads nowhere. Play all
 * plays these, in this order.
 */
@Composable
internal fun HomeRecent(
    title: String,
    songs: List<Song>,
    menu: RowMenuState,
    onPlayNow: (Song) -> Unit,
    onPlayAll: () -> Unit,
    onSeeAll: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = OpenTuneTheme.colors
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(start = Space.Large, end = Space.ScreenEdge, bottom = Space.Small),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val seeAll = onSeeAll?.let { Modifier.clip(HeadShape).clickable(interactionSource = null, indication = HeadPress, onClickLabel = stringResource(R.string.home_see_all), role = Role.Button, onClick = it) } ?: Modifier
            Row(
                Modifier
                    .weight(1f, fill = false)
                    .heightIn(min = 48.dp)
                    .then(seeAll)
                    .padding(horizontal = Space.ScreenEdge - Space.Large),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = OpenTuneType.Shelf, color = colors.text, modifier = Modifier.semantics { heading() })
                if (onSeeAll != null) Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(20.dp), tint = colors.textSecondary)
            }
            ChipButton(stringResource(R.string.home_play_all), onPlayAll, icon = R.drawable.ic_play)
        }
        songs.forEachIndexed { index, song ->
            LibrarySongRow(song, index, songs.size, menu, onPlay = { onPlayNow(song) }, modifier = Modifier.padding(horizontal = Space.Large))
        }
    }
}

private val HeadShape = RoundedCornerShape(16.dp)
private val HeadPress = PressIndication(HeadShape)
