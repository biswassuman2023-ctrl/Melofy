package com.opentune.app.ui.feature.home

import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.LocalActivity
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
import com.opentune.app.ui.feature.account.AccountActions
import com.opentune.app.ui.feature.account.AccountTask
import com.opentune.app.ui.feature.account.AccountUi
import com.opentune.app.ui.feature.account.AccountViewModel
import com.opentune.app.ui.feature.browse.BrowseLinks
import com.opentune.app.ui.feature.browse.BrowseViewModel
import com.opentune.app.ui.feature.browse.HomeBrowse
import com.opentune.app.ui.theme.OpenTuneType
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.domain.model.AccountState
import com.opentune.app.domain.model.ArtistCredit
import com.opentune.app.domain.model.DiscoveryGap
import com.opentune.app.domain.model.ProviderId
import com.opentune.app.domain.model.ProviderRef
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.components.fadingUnder
import com.opentune.app.ui.feature.library.RowMenu
import com.opentune.app.ui.feature.library.RowMenuState
import com.opentune.app.ui.feature.library.rememberRowMenu
import com.opentune.app.ui.light.CoverLight
import com.opentune.app.ui.light.CoverWash
import com.opentune.app.ui.theme.ControlSize
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space

/**
 * Home, connected to its view models. [padding] is the room the bars and the dock take up. Below
 * the user's own songs come the catalogue's sections ([browse], [browseLinks]).
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    padding: PaddingValues,
    links: HomeLinks,
    browse: BrowseViewModel,
    browseLinks: BrowseLinks,
    modifier: Modifier = Modifier,
    account: AccountViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    // The launch glass clears once Home has something to show (and Android learns how long that took).
    ReportDrawnWhen { ui.stage != HomeStage.Loading }
    val feed by browse.feed.collectAsStateWithLifecycle()
    val moods by browse.moods.collectAsStateWithLifecycle()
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
            onSettings = links.onSettings,
            onSources = links.onSources,
            songs = links.songs,
        )
    }
    val pictures by browse.pictures.collectAsStateWithLifecycle()
    val who by account.ui.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val accountActions = remember(account, activity) {
        AccountActions(
            onSignIn = { activity?.let(account::signIn) },
            onSignOut = account::signOut,
            onDelete = account::deleteAccount,
            onOpened = account::opened,
            onSync = account::syncNow,
            onKeepSettings = account::keepSettings,
            onKeepHistory = account::keepHistory,
        )
    }
    HomeContent(ui, actions, padding, modifier, light = light, kept = kept, account = who, accountActions = accountActions) {
        HomeBrowse(feed, moods, browseLinks, pictures = pictures)
    }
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
    account: AccountUi = AccountUi(AccountState.NotSetUp),
    accountActions: AccountActions = AccountActions(),
    /** The catalogue's sections, between the user's own songs and Recently played. */
    browse: @Composable () -> Unit = {},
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
            val turned = across > screenHeight
            val edge = if (turned) Space.Small else Space.Large
            // What stands above the first card: the greeting's row and, over songs to discover, their heading.
            val heading = with(LocalDensity.current) { OpenTuneType.Shelf.lineHeight.toDp() } + Space.Small
            val above = edge + ControlSize.Touch + TurnedGap + if (featured.areToDiscover()) heading else 0.dp
            val card = featuredCardSize(across, screenHeight, maxHeight - top - padding.calculateBottomPadding() - above, LocalDensity.current.fontScale)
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
                Spacer(Modifier.height(top + edge))
                HomeTop(ui.greeting, account.state, onYourMelofy = { panelOpen = true }, turned = turned)
                when (val stage = ui.stage) {
                    HomeStage.Loading -> HomeLoading(card.height, Modifier.padding(top = if (turned) TurnedGap else CarouselGap))
                    is HomeStage.Empty -> EmptyHome(lead, stage.why, actions.onFindSong, actions.onSources, actions.onRetry)
                    HomeStage.Failed -> HomeFailed(actions.onRetry, Modifier.padding(top = Space.XLarge))
                    is HomeStage.Ready -> Ready(stage, card, turned, actions, menu, browse)
                }
                // With no source turned on, the empty page has said so already: the sections would only repeat it.
                val saysNoSource = (ui.stage as? HomeStage.Empty)?.why == DiscoveryGap.NO_SOURCE
                if (ui.stage !is HomeStage.Ready && !saysNoSource) browse()
            }
        }
    }
    actions.songs?.let { RowMenu(menu, it) }
    YourMelofyPanel(
        visible = panelOpen,
        kept = kept,
        links = remember(actions) { YourMelofyLinks(actions.onLibrary, actions.onLibraryFiles, actions.onSettings) },
        // Not while an account is being deleted: how that ends must be seen.
        onDismiss = { if (account.task != AccountTask.DELETING) panelOpen = false },
        account = account,
        accountActions = accountActions,
    )
}

@Composable
private fun Ready(
    stage: HomeStage.Ready,
    card: DpSize,
    turned: Boolean,
    actions: HomeActions,
    menu: RowMenuState,
    browse: @Composable () -> Unit,
) {
    val songs = remember(stage.featured) { stage.featured.map { it.song } }
    val discovering = stage.featured.areToDiscover()
    val gap = if (turned) TurnedGap else CarouselGap
    if (discovering) DiscoverHeading(Modifier.padding(top = gap))
    if (stage.featured.isNotEmpty()) {
        FeaturedCarousel(
            songs = stage.featured,
            size = card,
            wide = turned,
            actions = remember(actions, songs, menu) {
                CarouselActions(
                    onPlay = { actions.onStartFrom(songs, it, false) },
                    onShuffle = { actions.onStartFrom(songs, it, true) },
                    onMore = { menu.open(it, null) },
                    onShown = actions.onCardShown,
                )
            },
            modifier = Modifier.padding(top = if (discovering) Space.Small else gap),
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
    browse()
    if (stage.recent.isNotEmpty()) {
        HomeRecent(
            title = stringResource(R.string.library_recently_played),
            songs = stage.recent,
            menu = menu,
            onPlayNow = actions.onPlayNow,
            onPlayAll = { actions.onPlayAll(stage.recent) },
            onSeeAll = actions.onSeeAll,
            modifier = Modifier.padding(top = RecentGap),
        )
    }
}

/** Above a carousel of songs to discover: what they are, as a heading. */
@Composable
private fun DiscoverHeading(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.home_discover_title),
        style = OpenTuneType.Shelf,
        color = OpenTuneTheme.colors.text,
        modifier = modifier.padding(horizontal = Space.ScreenEdge).semantics { heading() },
    )
}

private fun List<FeaturedSong>.areToDiscover() = isNotEmpty() && all { it.reason == FeaturedReason.Discover }

private val CarouselGap = 20.dp

/** Turned on its side, between the greeting and what follows. */
private val TurnedGap = 10.dp
private val RecentGap = 34.dp

/** The question stands about a third of the way down, as in the specification. */
private const val WORDS_AT = 0.32f

/** The name row and the greeting above the words. */
private val AboveWords: Dp = 118.dp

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
