package com.opentune.app.ui.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.ui.components.ChipButton
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.theme.Corner
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** A section's name as a heading; with [onSeeAll] the heading leads to all of it. */
@Composable
internal fun SectionHeading(title: String, modifier: Modifier = Modifier, onSeeAll: (() -> Unit)? = null, seeAllLabel: String? = null) {
    val colors = OpenTuneTheme.colors
    val lead = onSeeAll?.let {
        Modifier.clip(HeadShape).clickable(interactionSource = null, indication = HeadPress, onClickLabel = seeAllLabel, role = Role.Button, onClick = it)
    } ?: Modifier
    Row(
        modifier
            .padding(start = Space.Large)
            .heightIn(min = 48.dp)
            .then(lead)
            .padding(horizontal = Space.ScreenEdge - Space.Large),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = OpenTuneType.Shelf,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        if (onSeeAll != null) Icon(painterResource(R.drawable.ic_forward), null, Modifier.size(20.dp), tint = colors.textSecondary)
    }
}

/** Things side by side that scroll sideways, starting on the screen's edge. */
@Composable
internal fun <T> Shelf(items: List<T>, key: (T) -> String, modifier: Modifier = Modifier, gap: Dp = Space.Medium, item: @Composable (T) -> Unit) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Space.ScreenEdge),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        items(items, key = key) { item(it) }
    }
}

/** Where a section's tiles will be, while they load: shapes the size of the tiles, no motion. */
@Composable
internal fun TilesLoading(width: Dp, height: Dp, modifier: Modifier = Modifier, count: Int = 4) {
    val label = stringResource(R.string.browse_loading)
    val fill = OpenTuneTheme.colors.hairline
    Row(
        modifier.padding(horizontal = Space.ScreenEdge).semantics(mergeDescendants = true) { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
    ) {
        repeat(count) { Box(Modifier.size(width, height).clip(TileShape).background(fill)) }
    }
}

/** Why the catalogue's sections aren't there, in one quiet sentence, with Try again where it may help. */
@Composable
internal fun BrowseMissing(why: DiscoveryGap, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val text = stringResource(
        when (why) {
            DiscoveryGap.OFFLINE -> R.string.browse_offline
            DiscoveryGap.FAILED -> R.string.browse_failed
            DiscoveryGap.NO_SOURCE -> R.string.browse_no_source
            DiscoveryGap.NOTHING_FOUND -> R.string.browse_nothing
        },
    )
    Column(modifier.padding(horizontal = Space.ScreenEdge), verticalArrangement = Arrangement.spacedBy(Space.Small)) {
        Text(text, style = OpenTuneType.Body, color = colors.textSecondary)
        if (why == DiscoveryGap.OFFLINE || why == DiscoveryGap.FAILED) {
            ChipButton(stringResource(R.string.search_try_again), onRetry)
        }
    }
}

internal val TileShape = RoundedCornerShape(Corner.Cover)
internal val TilePress = PressIndication(TileShape, shrinks = true)
private val HeadShape = RoundedCornerShape(16.dp)
private val HeadPress = PressIndication(HeadShape)

/** Words and signs on a picture or a mood are white in both themes, on its own darkened part. */
internal val OnPicture = Color.White

/** Above this text size, tiles make more room for their words. */
internal const val LARGE_TEXT = 1.3f

/** Tile sizes, in one place. */
internal object Tiles {
    val Collection = 156.dp
    val Playlist = 160.dp
    val Video = 268.dp
    val MoodWidth = 164.dp

    /** A mood card, about 1.7 times as wide on a phone. */
    val MoodCard = 104.dp
    val GenreWidth = 176.dp
    val GenreHeight = 52.dp
}

/** Between one section and the next: more than the little a heading's own height leaves below it. */
internal val SectionGap = 34.dp

/** The height a row of [Tiles.Collection] tiles takes, words included, for its loading shapes. */
internal val CollectionShelfHeight = Tiles.Collection + 56.dp
