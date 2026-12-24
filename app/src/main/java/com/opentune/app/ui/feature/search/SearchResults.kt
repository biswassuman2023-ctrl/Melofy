package com.opentune.app.ui.feature.search

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.artistLine
import com.opentune.app.domain.model.isOnOwnServer
import com.opentune.app.ui.components.Anchor
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.SongRow
import com.opentune.app.ui.components.WellInset
import com.opentune.app.ui.components.boundsOnScreen
import com.opentune.app.ui.components.inWell
import com.opentune.app.ui.components.playingFormatOf
import com.opentune.app.ui.components.songLength
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** What can be done with a song found. [onMore] is told where the song is on screen, for its menu. */
internal class ResultActions(val onPlay: (Song) -> Unit, val onMore: (Song, Rect?) -> Unit, val onRetry: () -> Unit)

/**
 * The songs found: the first set apart in its own light ([FeaturedResult]), the rest in rows. When a source failed, a notice
 * between them says so. TalkBack hears how many were found.
 */
internal fun LazyListScope.results(stage: SearchStage.Results, actions: ResultActions, topLight: TopLight?) {
    val first = stage.songs.first()
    item(key = "count", contentType = "count") { FoundCount(stage.songs.size) }
    item(key = "top:${first.id.value}", contentType = "top") { FeaturedResult(first, topLight, actions) }
    if (stage.missing) {
        item(key = "missing", contentType = "missing") { SomeMissing(actions.onRetry) }
    }
    val rest = stage.songs.drop(1)
    if (rest.isNotEmpty()) {
        item(key = "more", contentType = "more") { MoreSongs() }
    }
    itemsIndexed(rest, key = { _, song -> "song:${song.id.value}" }, contentType = { _, _ -> "song" }) { index, song ->
        val anchor = remember { Anchor() }
        SongRow(
            title = song.title,
            artist = song.artistLine,
            coverUrl = song.artwork?.url,
            onPlay = { actions.onPlay(song) },
            onMore = { actions.onMore(song, anchor.bounds) },
            modifier = Modifier.inWell(index, rest.size).onGloballyPositioned { anchor.bounds = it.boundsOnScreen() },
            length = song.duration.songLength(),
            format = playingFormatOf(song.id),
            fromOwnServer = song.isOnOwnServer,
        )
    }
}

/** The heading over the other songs, on the well's inner edge. */
@Composable
private fun MoreSongs() {
    Text(
        text = stringResource(R.string.search_more_songs),
        style = OpenTuneType.Section,
        color = OpenTuneTheme.colors.text,
        modifier = Modifier
            .padding(start = WellInset, top = Space.XLarge, bottom = Space.Medium)
            .semantics { heading() },
    )
}

/** Grey shapes where the songs will be. */
internal fun LazyListScope.loading() {
    item(key = "loading", contentType = "loading") { LoadingShapes() }
}

/** Says, to TalkBack only, how many songs were found. */
@Composable
private fun FoundCount(count: Int) {
    val found = pluralStringResource(R.plurals.search_found, count, count)
    Box(
        Modifier.fillMaxWidth().height(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = found
        },
    )
}

@Composable
private fun SomeMissing(onRetry: () -> Unit) {
    val colors = OpenTuneTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = Space.Medium).semantics(mergeDescendants = false) {
            liveRegion = LiveRegionMode.Polite
        },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_offline), null, Modifier.size(ControlSize.Icon).clearAndSetSemantics { }, tint = colors.warning)
        Text(stringResource(R.string.search_some_missing), style = OpenTuneType.Artist, color = colors.text, modifier = Modifier.weight(1f))
        ChipButton(stringResource(R.string.search_try_again), onRetry)
    }
}

@Composable
private fun LoadingShapes() {
    val effects = OpenTuneTheme.effects
    val pulse = if (effects.lessMotion) {
        PULSE_LOW
    } else {
        val transition = rememberInfiniteTransition("loading")
        val value by transition.animateFloat(PULSE_LOW, PULSE_HIGH, infiniteRepeatable(tween(PULSE_MILLIS), RepeatMode.Reverse), "pulse")
        value
    }
    val searching = stringResource(R.string.search_loading)
    Column(
        modifier = Modifier.fillMaxWidth().alpha(pulse).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = searching
        },
        verticalArrangement = Arrangement.spacedBy(Space.Small),
    ) {
        Row(Modifier.padding(vertical = Space.Small), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Shape(SlabSize, SlabSize, Corner.Slab)
            Column(Modifier.height(SlabSize), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)) {
                Shape(140.dp, 22.dp, 11.dp)
                Shape(100.dp, 22.dp, 11.dp)
                Shape(84.dp, 14.dp, 7.dp)
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.Small)) {
                    Shape(ControlSize.Touch, ControlSize.Touch, ControlSize.Touch / 2)
                }
            }
        }
        Spacer(Modifier.height(Space.XLarge + Space.Medium + 24.dp))
        Column {
            repeat(LOADING_ROWS) {
                Row(
                    modifier = Modifier.fillMaxWidth().inWell(it, LOADING_ROWS).height(ControlSize.Row),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Shape(52.dp, 52.dp, Corner.Thumb)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Shape(160.dp - (it * 18).dp, 14.dp, 7.dp)
                        Shape(96.dp, 11.dp, 6.dp)
                    }
                    Shape(30.dp, 11.dp, 6.dp)
                    Spacer(Modifier.size(ControlSize.Touch))
                }
            }
        }
    }
}

@Composable
private fun Shape(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp) = Box(
    Modifier.width(width).height(height).background(OpenTuneTheme.colors.text.copy(alpha = SHAPE_FILL), RoundedCornerShape(corner)),
)

private const val LOADING_ROWS = 4
private const val SHAPE_FILL = 0.09f
private const val PULSE_LOW = 0.55f
private const val PULSE_HIGH = 1f
private const val PULSE_MILLIS = 900
