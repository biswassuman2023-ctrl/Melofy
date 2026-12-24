package com.opentune.app.ui.feature.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.BrowseFeed
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.repository.Browsed
import com.opentune.app.ui.components.PressIndication
import com.opentune.app.ui.components.fadingUnder
import com.opentune.app.ui.glass.GlassKind
import com.opentune.app.ui.glass.GlassSurface
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWash
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.Space

/** Explore, connected to its view model. */
@Composable
fun ExploreScreen(viewModel: BrowseViewModel, padding: PaddingValues, links: BrowseLinks, onSearch: () -> Unit, modifier: Modifier = Modifier) {
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val moods by viewModel.moods.collectAsStateWithLifecycle()
    val light by viewModel.lead.collectAsStateWithLifecycle()
    val pictures by viewModel.pictures.collectAsStateWithLifecycle()
    ExploreContent(feed, moods, links, onSearch, padding, modifier, light, pictures)
}

/**
 * Explore: what the catalogue offers, apart from the user's own. A way into Search, the moods as a
 * grid of photographs ([pictures]), the newest release large and the others side by side, music videos, the genres, then every
 * shelf of mixes. It stands in the [light] of that release's cover, and scrolls under the status bar
 * and the dock.
 */
@Composable
fun ExploreContent(
    feed: Browsed<BrowseFeed>,
    moods: Browsed<List<MoodCategory>>,
    links: BrowseLinks,
    onSearch: () -> Unit,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    light: CoverLight? = null,
    pictures: Map<CollectionRef, String> = emptyMap(),
) = CoverWash(light, modifier.fillMaxSize()) {
    val direction = LocalLayoutDirection.current
    val top = padding.calculateTopPadding()
    Column(
        Modifier
            .fillMaxSize()
            .fadingUnder(gone = top, clear = top + Space.XLarge, bottom = padding.calculateBottomPadding())
            .verticalScroll(rememberScrollState())
            .padding(
                start = padding.calculateStartPadding(direction),
                end = padding.calculateEndPadding(direction),
                bottom = padding.calculateBottomPadding(),
            ),
    ) {
        Spacer(Modifier.height(top + Space.Large))
        Text(
            stringResource(R.string.explore_title),
            style = if (windowIsTurned()) OpenTuneType.Title else OpenTuneType.Hero,
            color = OpenTuneTheme.colors.text,
            modifier = Modifier.padding(horizontal = Space.ScreenEdge).semantics { heading() },
        )
        SearchEntry(onSearch, Modifier.padding(horizontal = Space.ScreenEdge).padding(top = Space.Large))
        MoodGrid(moods, pictures, links)
        when (feed) {
            Browsed.Loading -> {
                SectionHeading(stringResource(R.string.browse_albums), Modifier.padding(top = SectionGap))
                LeadLoading(Modifier.padding(bottom = Space.Large))
                TilesLoading(Tiles.Collection, CollectionShelfHeight)
            }
            is Browsed.Missing -> BrowseMissing(feed.why, links.onRetry, Modifier.padding(top = SectionGap))
            is Browsed.Ready -> FeedSections(feed.value, links, mixes = 0, lead = leadRelease(feed.value))
        }
        GenreGrid(moods, links)
        (feed as? Browsed.Ready)?.value?.mixes?.forEach { MixShelf(it, links) }
        if (moods is Browsed.Missing && feed !is Browsed.Missing) BrowseMissing(moods.why, links.onRetry, Modifier.padding(top = SectionGap))
    }
}

/** A frost field that is a way into Search, not a field: pressing it opens Search, ready to type. */
@Composable
private fun SearchEntry(onSearch: () -> Unit, modifier: Modifier = Modifier) {
    val colors = OpenTuneTheme.colors
    GlassSurface(GlassKind.FROST, CircleShape, modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(CircleShape)
                .clickable(interactionSource = null, indication = EntryPress, role = Role.Button, onClick = onSearch)
                .padding(horizontal = Space.Large),
            horizontalArrangement = Arrangement.spacedBy(Space.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(22.dp), tint = colors.textSecondary)
            Text(stringResource(R.string.explore_search), style = OpenTuneType.Body, color = colors.textSecondary)
        }
    }
}

private val EntryPress = PressIndication(CircleShape)
