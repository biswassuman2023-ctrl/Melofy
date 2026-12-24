package com.opentune.app.ui.feature.browse

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.opentune.app.R
import com.opentune.app.domain.model.BrowseFeed
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionCard
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionRef
import com.opentune.app.domain.model.MoodCategory
import com.opentune.app.domain.model.MoodGroup
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.repository.Browsed
import com.opentune.app.ui.theme.Space

/** Where the catalogue's tiles lead. */
@Immutable
class BrowseLinks(
    val onMood: (MoodCategory) -> Unit,
    val onCollection: (CollectionCard) -> Unit,
    /** A music video pressed: its sound plays, as a song. */
    val onPlayVideo: (Song) -> Unit,
    /** A video held, or its More for TalkBack: the song's menu. */
    val onVideoMore: (Song) -> Unit,
    /** All of the moods, the albums or the videos: the Explore tab. */
    val onExplore: () -> Unit,
    val onRetry: () -> Unit,
)

/**
 * Home's part from the catalogue, below the user's own songs: moods, new albums and singles, music
 * videos and two of the catalogue's mixes. Each section is left out until it has something, and a
 * failure is said once, quietly, rather than in every section.
 */
@Composable
internal fun HomeBrowse(
    feed: Browsed<BrowseFeed>,
    moods: Browsed<List<MoodCategory>>,
    links: BrowseLinks,
    modifier: Modifier = Modifier,
    pictures: Map<CollectionRef, String> = emptyMap(),
) {
    Column(modifier.fillMaxWidth()) {
        MoodSection(moods, pictures, links, take = HOME_MOODS, onSeeAll = links.onExplore)
        when (feed) {
            Browsed.Loading -> {
                SectionHeading(stringResource(R.string.browse_albums), Modifier.padding(top = SectionGap))
                TilesLoading(Tiles.Collection, CollectionShelfHeight)
            }
            is Browsed.Missing -> if (moods !is Browsed.Missing) BrowseMissing(feed.why, links.onRetry, Modifier.padding(top = SectionGap))
            is Browsed.Ready -> FeedSections(feed.value, links, mixes = HOME_MIXES, onSeeAll = links.onExplore)
        }
        if (moods is Browsed.Missing && feed is Browsed.Missing) BrowseMissing(feed.why, links.onRetry, Modifier.padding(top = SectionGap))
    }
}

/** The moods (or the first [take] of them) on one sideways shelf, as Explore's photographic cards. */
@Composable
internal fun MoodSection(
    moods: Browsed<List<MoodCategory>>,
    pictures: Map<CollectionRef, String>,
    links: BrowseLinks,
    take: Int,
    onSeeAll: (() -> Unit)? = null,
) {
    when (moods) {
        Browsed.Loading -> {
            SectionHeading(stringResource(R.string.browse_moods), Modifier.padding(top = SectionGap))
            TilesLoading(Tiles.MoodWidth, Tiles.MoodCard)
        }
        is Browsed.Missing -> Unit
        is Browsed.Ready -> {
            val shown = moods.value.filter { it.group == MoodGroup.MOOD }.ifEmpty { moods.value }.take(take)
            SectionHeading(
                stringResource(R.string.browse_moods),
                Modifier.padding(top = SectionGap),
                onSeeAll = onSeeAll,
                seeAllLabel = stringResource(R.string.browse_see_all_in_explore),
            )
            // One height for all: larger with the user's text, whose names may take two lines.
            val height = Tiles.MoodCard * LocalDensity.current.fontScale.coerceIn(1f, TALLEST_CARD)
            Shelf(shown, key = { it.ref.key() }, gap = SmallGap) { mood ->
                MoodCard(mood, pictures[mood.ref], { links.onMood(mood) }, Modifier.size(Tiles.MoodWidth, height))
            }
        }
    }
}

/** The release Explore leads with, and whose light it stands in: the first that has a cover, or none. */
internal fun leadRelease(feed: BrowseFeed): CollectionCard? = feed.albums.firstOrNull { it.artwork != null }

/**
 * New albums and singles, music videos, then up to [mixes] of the catalogue's shelves of mixes.
 * With a [lead], that release stands large above the others and isn't repeated among them.
 */
@Composable
internal fun FeedSections(
    feed: BrowseFeed,
    links: BrowseLinks,
    mixes: Int,
    onSeeAll: (() -> Unit)? = null,
    lead: CollectionCard? = null,
) {
    val seeAll = stringResource(R.string.browse_see_all_in_explore)
    if (feed.albums.isNotEmpty()) {
        SectionHeading(stringResource(R.string.browse_albums), Modifier.padding(top = SectionGap), onSeeAll, seeAll)
        val others = feed.albums.filter { it.ref != lead?.ref }
        lead?.let { LeadRelease(it, { links.onCollection(it) }, Modifier.padding(bottom = if (others.isEmpty()) 0.dp else Space.Large)) }
        if (others.isNotEmpty()) CollectionShelf(others, links)
    }
    if (feed.videos.isNotEmpty()) {
        SectionHeading(stringResource(R.string.browse_videos), Modifier.padding(top = SectionGap), onSeeAll, seeAll)
        Shelf(feed.videos, key = { it.id.value }) { song ->
            VideoTile(song, { links.onPlayVideo(song) }, { links.onVideoMore(song) }, Tiles.Video)
        }
    }
    feed.mixes.take(mixes).forEach { shelf -> MixShelf(shelf, links) }
}

@Composable
internal fun MixShelf(shelf: BrowseShelf, links: BrowseLinks) {
    SectionHeading(shelf.title, Modifier.padding(top = SectionGap))
    CollectionShelf(shelf.collections, links)
}

@Composable
internal fun CollectionShelf(cards: List<CollectionCard>, links: BrowseLinks) =
    Shelf(cards, key = { it.ref.key() }) { card ->
        CollectionTile(card, { links.onCollection(card) }, if (card.kind == CollectionKind.PLAYLIST) Tiles.Playlist else Tiles.Collection)
    }

private val SmallGap = 10.dp
private const val HOME_MOODS = 10
private const val HOME_MIXES = 2

/** A tile's key in a lazy row: text, because the row saves its items' state by key. */
internal fun com.opentune.app.domain.model.CollectionRef.key(): String = "${providerId.value}/$id/${params.orEmpty()}"
