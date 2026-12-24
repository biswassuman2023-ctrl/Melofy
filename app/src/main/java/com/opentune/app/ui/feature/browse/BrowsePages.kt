package com.opentune.app.ui.feature.browse

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.R
import com.opentune.app.domain.model.BrowseShelf
import com.opentune.app.domain.model.CollectionKind
import com.opentune.app.domain.model.CollectionPage
import com.opentune.app.domain.model.Song
import com.opentune.app.ui.components.Artwork
import com.opentune.app.ui.feature.library.LibraryFailed
import com.opentune.app.ui.feature.library.LibraryNotice
import com.opentune.app.ui.feature.library.LibraryPage
import com.opentune.app.ui.feature.library.LibrarySongRow
import com.opentune.app.ui.feature.library.PlayButtons
import com.opentune.app.ui.feature.library.RowMenu
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.feature.library.rememberRowMenu
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.OpenTuneType
import com.opentune.app.ui.theme.SongText
import com.opentune.app.ui.theme.Space

/** A mood's or genre's page: its name, then the catalogue's shelves of playlists for it. */
@Composable
fun MoodScreen(viewModel: MoodViewModel, padding: PaddingValues, links: BrowseLinks, onBack: () -> Unit) {
    val page by viewModel.page.collectAsStateWithLifecycle()
    MoodContent(viewModel.title, page, links, onBack, viewModel::retry, padding)
}

@Composable
fun MoodContent(title: String, page: PageState<List<BrowseShelf>>, links: BrowseLinks, onBack: () -> Unit, onRetry: () -> Unit, padding: PaddingValues) {
    // The shelves run to the screen's edges, so the page's own sides are taken off them.
    LibraryPage(title, onBack, padding) {
        when (page) {
            PageState.Loading -> item(key = "loading") {
                Column(Modifier.padding(top = Space.Large).bleed(Space.Large)) { TilesLoading(Tiles.Collection, CollectionShelfHeight) }
            }
            is PageState.Failed -> item(key = "failed") { PageFailed(page, onRetry, onBack) }
            is PageState.Ready -> {
                if (page.value.isEmpty()) {
                    item(key = "nothing") { LibraryNotice(stringResource(R.string.browse_nothing_title), stringResource(R.string.browse_nothing), Modifier.padding(top = Space.XLarge)) }
                }
                page.value.forEachIndexed { index, shelf ->
                    item(key = "shelf:$index") {
                        Column(Modifier.bleed(Space.Large)) { MixShelf(shelf, links) }
                    }
                }
            }
        }
    }
}

/** An album's or playlist's page, connected to its view model and to what plays it. */
@Composable
fun CollectionScreen(viewModel: CollectionViewModel, padding: PaddingValues, play: CollectionPlay, onBack: () -> Unit) {
    val page by viewModel.page.collectAsStateWithLifecycle()
    CollectionContent(viewModel.title, page, play, onBack, viewModel::retry, padding)
}

/** What an album's page can play, and each song's menu. */
class CollectionPlay(
    val onPlay: (List<Song>, Song?, Boolean) -> Unit,
    val songs: SongListActions?,
)

/**
 * An album or playlist: its cover and names, Play and Shuffle, then its songs. Pressing a song
 * plays the whole list from it, as in the Library's own lists.
 */
@Composable
fun CollectionContent(title: String, page: PageState<CollectionPage>, play: CollectionPlay, onBack: () -> Unit, onRetry: () -> Unit, padding: PaddingValues) {
    val menu = rememberRowMenu()
    // Turned on its side the buttons stand beside the cover, or the dock would cover them.
    val turned = LocalWindowInfo.current.containerSize.let { it.width > it.height }
    LibraryPage(title, onBack, padding) {
        when (page) {
            PageState.Loading -> item(key = "loading") {
                TilesLoading(CoverSide, CoverSide, Modifier.padding(top = Space.Large).bleed(Space.Large), count = 1)
            }
            is PageState.Failed -> item(key = "failed") { PageFailed(page, onRetry, onBack) }
            is PageState.Ready -> {
                val songs = page.value.songs
                val onPlay = { play.onPlay(songs, null, false) }
                val onShuffle = { play.onPlay(songs, null, true) }
                if (turned) {
                    item(key = "cover") {
                        CollectionHead(page.value, Modifier.padding(bottom = Space.Large)) { PlayButtons(onPlay, onShuffle, room = BesideCover) }
                    }
                } else {
                    item(key = "cover") { CollectionHead(page.value) }
                    item(key = "buttons") { PlayButtons(onPlay, onShuffle) }
                }
                itemsIndexed(songs, key = { _, song -> song.id.value }) { index, song ->
                    LibrarySongRow(song, index, songs.size, menu, onPlay = { play.onPlay(songs, song, false) })
                }
            }
        }
    }
    play.songs?.let { RowMenu(menu, it) }
}

/** The cover, what it is and whose, and how many songs and how long; [buttons] under those words. */
@Composable
private fun CollectionHead(page: CollectionPage, modifier: Modifier = Modifier, buttons: @Composable () -> Unit = {}) {
    val colors = OpenTuneTheme.colors
    val card = page.card
    val kind = stringResource(
        when (card.kind) {
            CollectionKind.ALBUM -> R.string.browse_album
            CollectionKind.SINGLE -> R.string.browse_single
            CollectionKind.EP -> R.string.browse_ep
            CollectionKind.PLAYLIST -> R.string.browse_playlist
        },
    )
    Row(
        modifier.fillMaxWidth().padding(top = Space.Large, start = Space.Small, end = Space.Small),
        horizontalArrangement = Arrangement.spacedBy(Space.Large),
        verticalAlignment = Alignment.Bottom,
    ) {
        Artwork(card.artwork?.url, card.title, Modifier.size(CoverSide).clip(TileShape).border(1.dp, colors.hairline, TileShape))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SongText(kind, OpenTuneType.Label, color = colors.textSecondary)
            card.subtitle?.let { SongText(it, OpenTuneType.Song, color = colors.text, maxLines = 3) }
            page.detail?.let { SongText(it, OpenTuneType.Artist, color = colors.textSecondary, maxLines = 2) }
            buttons()
        }
    }
}

@Composable
private fun PageFailed(page: PageState.Failed, onRetry: () -> Unit, onBack: () -> Unit) = when {
    page.gone -> LibraryNotice(
        stringResource(R.string.browse_gone_title),
        stringResource(R.string.browse_gone_detail),
        Modifier.padding(top = Space.XLarge),
        action = stringResource(R.string.settings_back),
        onAction = onBack,
    )
    page.offline -> LibraryNotice(
        stringResource(R.string.browse_offline_title),
        stringResource(R.string.browse_offline),
        Modifier.padding(top = Space.XLarge),
        action = stringResource(R.string.search_try_again),
        onAction = onRetry,
        failed = true,
    )
    else -> LibraryFailed(onRetry, Modifier.padding(top = Space.XLarge))
}

private val CoverSide = 160.dp
private val BesideCover = PaddingValues(top = Space.Small)

/** Wider than the list's padding by [by] at each side, so a sideways shelf runs to the screen's edges. */
internal fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val wide = constraints.copy(minWidth = constraints.minWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2)
    val placeable = measurable.measure(wide)
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(-extra, 0) }
}
