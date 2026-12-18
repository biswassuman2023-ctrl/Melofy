package com.opentune.app.ui.feature.home

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.opentune.app.R
import com.opentune.app.ui.theme.OpenTuneType
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.components.fadingUnder
import com.opentune.app.ui.feature.library.RowMenu
import com.opentune.app.ui.feature.library.RowMenuState
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.feature.library.rememberRowMenu
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWash
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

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
    val onStartFrom: (List<Song>, Song, Boolean) -> Unit,
    val onPlayNow: (Song) -> Unit,
    val onPlayAll: (List<Song>) -> Unit,
    val songs: SongListActions,
)

/** Home, connected to its view model. [padding] is the room the bars and the dock take up. */
@Composable
fun HomeScreen(viewModel: HomeViewModel, padding: PaddingValues, links: HomeLinks, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val kept by viewModel.yourMelofy.collectAsStateWithLifecycle()
    val light by viewModel.cardLight.collectAsStateWithLifecycle()
    val actions = remember(viewModel, links) {
        HomeActions(
            onStartFrom = links.onStartFrom,
            onPlayNow = links.onPlayNow,
            onPlayAll = links.onPlayAll,
            onSeeAll = links.onRecentlyPlayed,
            onFindSong = links.onFindSong,
            onRetry = viewModel::retry,
            onCardShown = viewModel::onCardShown,
            onLibrary = links.onLibrary,
            onLibraryFiles = links.onLibraryFiles,
            songs = links.songs,
        )
    }
    HomeContent(ui, actions, padding, modifier, light = light, kept = kept)
}

/**
 * The name and the greeting, then the songs played most as cards to swipe through, then the ones
 * played last. With nothing played yet, a question on the waterline and the way to Search. The card
 * in view lights the top of the screen with its cover. It scrolls under the status bar and the dock.
 */
@Composable
fun HomeContent(
    ui: HomeUiState,
    actions: HomeActions,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    light: CoverLight? = null,
    kept: YourMelofy? = null,
) {
    val direction = LocalLayoutDirection.current
    val top = padding.calculateTopPadding()
    val menu = rememberRowMenu()
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    val featured = (ui.stage as? HomeStage.Ready)?.featured.orEmpty()
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    CoverWash(light.takeIf { featured.isNotEmpty() }, modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val across = maxWidth - padding.calculateStartPadding(direction) - padding.calculateEndPadding(direction)
            val lead = max(Space.XXLarge, maxHeight * WORDS_AT - top - AboveWords)
            val card = featuredCardSize(across, screenHeight, maxHeight - top - padding.calculateBottomPadding() - Space.Large * 2)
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
                HomeTop(ui.greeting, onYourMelofy = { panelOpen = true })
                when (val stage = ui.stage) {
                    HomeStage.Loading -> HomeLoading(card.height, Modifier.padding(top = CarouselGap))
                    is HomeStage.Empty -> EmptyHome(lead, stage.why, actions.onFindSong, actions.onRetry)
                    HomeStage.Failed -> HomeFailed(actions.onRetry, Modifier.padding(top = Space.XLarge))
                    is HomeStage.Ready -> Ready(stage, card, actions, menu)
                }
            }
        }
    }
    actions.songs?.let { RowMenu(menu, it) }
    if (panelOpen) {
        YourMelofyPanel(kept, remember(actions) { YourMelofyLinks(actions.onLibrary, actions.onLibraryFiles) }, onDismiss = { panelOpen = false })
    }
}

@Composable
private fun Ready(
    stage: HomeStage.Ready,
    card: DpSize,
    actions: HomeActions,
    menu: RowMenuState,
) {
    val songs = remember(stage.featured) { stage.featured.map { it.song } }
    val discovering = stage.featured.isNotEmpty() && stage.featured.all { it.reason == FeaturedReason.Discover }
    if (discovering) DiscoverHeading(Modifier.padding(top = CarouselGap))
    if (stage.featured.isNotEmpty()) {
        FeaturedCarousel(
            songs = stage.featured,
            size = card,
            actions = remember(actions, songs, menu) {
                CarouselActions(
                    onPlay = { actions.onStartFrom(songs, it, false) },
                    onShuffle = { actions.onStartFrom(songs, it, true) },
                    onMore = { menu.open(it, null) },
                    onShown = actions.onCardShown,
                )
            },
            modifier = Modifier.padding(top = if (discovering) Space.Small else CarouselGap),
        )
    }
    if (stage.recent.isNotEmpty()) {
        HomeRecent(
            title = stringResource(R.string.library_recently_played),
            songs = stage.recent,
            menu = menu,
            onPlayNow = actions.onPlayNow,
            onPlayAll = { actions.onPlayAll(stage.recent) },
            onSeeAll = actions.onSeeAll,
            modifier = Modifier.padding(top = if (stage.featured.isEmpty()) CarouselGap else RecentGap),
        )
    }
    if (stage.discover.isNotEmpty()) {
        HomeRecent(
            title = stringResource(R.string.home_discover_more),
            songs = stage.discover,
            menu = menu,
            onPlayNow = actions.onPlayNow,
            onPlayAll = { actions.onPlayAll(stage.discover) },
            onSeeAll = null,
            modifier = Modifier.padding(top = RecentGap),
        )
    }
}

/** Above a carousel of songs to discover: what they are, as a heading. */
@Composable
private fun DiscoverHeading(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.home_discover_title),
        style = OpenTuneType.Section,
        color = OpenTuneTheme.colors.text,
        modifier = modifier.padding(horizontal = Space.ScreenEdge).semantics { heading() },
    )
}

private val CarouselGap = 20.dp
private val RecentGap = 28.dp

/** The question stands about a third of the way down, as in the specification. */
private const val WORDS_AT = 0.32f

/** The name row and the greeting above the words. */
private val AboveWords: Dp = 110.dp

private val PreviewActions = HomeActions({ _, _, _ -> }, {}, {}, {}, {})

@Preview
@Composable
private fun ReadyPreview() = OpenTuneTheme {
    val song = { id: String, title: String ->
        Song(SongId(id), title, listOf(ArtistCredit("Low Signal")), null, null, null, setOf(ProviderRef(ProviderId("preview"), id)))
    }
    HomeContent(
        HomeUiState(
            DayPart.EVENING,
            HomeStage.Ready(
                listOf(FeaturedSong(song("a", "Night Bus Home"), FeaturedReason.Played(14)), FeaturedSong(song("b", "Hollow"), FeaturedReason.Favourite)),
                listOf(song("c", "Rosewater"), song("d", "Undertow")),
            ),
        ),
        PreviewActions,
        PaddingValues(top = 24.dp),
    )
}

@Preview
@Composable
private fun EmptyPreview() = OpenTuneTheme(darkTheme = false) {
    HomeContent(HomeUiState(DayPart.MORNING, HomeStage.Empty()), PreviewActions, PaddingValues(top = 24.dp))
}
