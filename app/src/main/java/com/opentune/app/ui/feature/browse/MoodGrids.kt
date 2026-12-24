package com.opentune.app.ui.feature.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.MoodGroup
import com.opentune.app.domain.repository.Browsed
import com.opentune.app.ui.light.Oklch
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/**
 * How many cards each row of a grid holds, so that no row has a hole: what doesn't fill a row of
 * [columns] comes last, and those cards stretch. 11 in 2 columns is five pairs, then one wide card.
 */
internal fun moodRows(count: Int, columns: Int): List<Int> {
    if (count <= 0 || columns <= 0) return emptyList()
    val left = count % columns
    return List(count / columns) { columns } + listOfNotNull(left.takeIf { it > 0 })
}

/** How many rows the genres take: few of them stay on one. */
internal fun genreRows(count: Int): Int = ((count + 2) / 3).coerceIn(1, 3)

/** Explore's moods as a grid of [MoodCard]s: two columns on a phone, more as the window widens. */
@Composable
internal fun MoodGrid(moods: Browsed<List<MoodCategory>>, pictures: Map<CollectionRef, String>, links: BrowseLinks) {
    when (moods) {
        Browsed.Loading -> {
            SectionHeading(stringResource(R.string.browse_moods_and_moments), Modifier.padding(top = SectionGap))
            TilesLoading(Tiles.MoodWidth, Tiles.MoodCard, count = 2)
        }
        is Browsed.Missing -> Unit
        is Browsed.Ready -> {
            val shown = moods.value.filter { it.group == MoodGroup.MOOD }
            if (shown.isEmpty()) return
            SectionHeading(stringResource(R.string.browse_moods_and_moments), Modifier.padding(top = SectionGap))
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Space.ScreenEdge)) {
                val columns = (maxWidth / GridCell).toInt().coerceIn(2, 6)
                Column(verticalArrangement = Arrangement.spacedBy(GridGap)) {
                    var from = 0
                    moodRows(shown.size, columns).forEach { across ->
                        MoodRow(shown.subList(from, from + across), pictures, links)
                        from += across
                    }
                }
            }
        }
    }
}

/** One row of cards, all of one height: taller with the user's text, whose names may take two lines. */
@Composable
private fun MoodRow(moods: List<MoodCategory>, pictures: Map<CollectionRef, String>, links: BrowseLinks) {
    val height = Tiles.MoodCard * LocalDensity.current.fontScale.coerceIn(1f, TALLEST_CARD)
    Row(Modifier.fillMaxWidth().height(height), horizontalArrangement = Arrangement.spacedBy(GridGap)) {
        moods.forEach { mood -> MoodCard(mood, pictures[mood.ref], { links.onMood(mood) }, Modifier.weight(1f).fillMaxHeight()) }
    }
}

/** Explore's genres: a compact sideways grid of quiet tiles, unlike the moods. Nothing until there are some. */
@Composable
internal fun GenreGrid(moods: Browsed<List<MoodCategory>>, links: BrowseLinks) {
    val genres = (moods as? Browsed.Ready)?.value?.filter { it.group == MoodGroup.GENRE }.orEmpty()
    if (genres.isEmpty()) return
    val textSize = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val height = Tiles.GenreHeight * textSize
    val width = Tiles.GenreWidth * textSize.coerceAtMost(WIDEST_GENRE)
    val rows = genreRows(genres.size)
    SectionHeading(stringResource(R.string.browse_genres), Modifier.padding(top = SectionGap))
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier.fillMaxWidth().height(height * rows + GridGap * (rows - 1)),
        contentPadding = PaddingValues(horizontal = Space.ScreenEdge),
        horizontalArrangement = Arrangement.spacedBy(GridGap),
        verticalArrangement = Arrangement.spacedBy(GridGap),
    ) {
        items(genres, key = { it.ref.key() }) { genre ->
            GenreTile(genre, { links.onMood(genre) }, Modifier.size(width, height))
        }
    }
}

/** A genre's name beside a small disc of its own light, parted by a waterline. */
@Composable
private fun GenreTile(genre: MoodCategory, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    val disc = remember(genre.colour, genre.title) {
        val hue = moodHue(genre.colour, genre.title)
        val low = Oklch(0.46f, 0.10f, (hue + 26f) % 360f).toColor()
        Brush.verticalGradient(0f to Oklch(0.80f, 0.11f, hue).toColor(), 0.56f to Oklch(0.68f, 0.13f, hue).toColor(), 0.58f to low, 1f to low)
    }
    Row(
        modifier
            .clip(TileShape)
            .background(colors.text.copy(alpha = GENRE_FILL))
            .border(1.dp, colors.hairline, TileShape)
            .clickable(interactionSource = null, indication = TilePress, role = Role.Button, onClick = onOpen)
            .padding(horizontal = Space.Medium),
        horizontalArrangement = Arrangement.spacedBy(Space.Medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp).background(disc, CircleShape))
        Text(genre.title, Modifier.weight(1f), color = colors.text, style = OpenTuneType.Song, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val GridCell = 170.dp
private val GridGap = 10.dp
private const val GENRE_FILL = 0.065f
private const val WIDEST_GENRE = 1.6f
internal const val TALLEST_CARD = 1.5f
