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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.opentune.app.domain.model.Song
import com.opentune.app.domain.model.SongId
import com.opentune.app.ui.components.WhiteStatusBarIcons
import com.opentune.app.ui.feature.library.SongListActions
import com.opentune.app.ui.theme.OpenTuneTheme
import com.opentune.app.ui.theme.Space
import java.time.DayOfWeek
import kotlin.time.Duration.Companion.seconds

/** What Home can be asked to do; all of it leads elsewhere, except Play. */
@Immutable
class HomeActions(
    /** Search, with the keyboard up. */
    val onSearch: () -> Unit,
    val onSettings: () -> Unit,
    val onTogglePlay: () -> Unit,
    val onOpenQueue: () -> Unit,
    /** Search, as it was left. */
    val onFindSong: () -> Unit,
    /** A song of Recently played, after the one playing. */
    val onPlayNow: (Song) -> Unit = {},
    /** Null only where no song played is shown (previews). */
    val songs: SongListActions? = null,
)

/** Where Home's buttons lead, outside Home. */
@Immutable
class HomeLinks(
    val onSearch: () -> Unit,
    val onSettings: () -> Unit,
    val onOpenQueue: () -> Unit,
    val onFindSong: () -> Unit,
    val onPlayNow: (Song) -> Unit,
    val songs: SongListActions,
)

/** Home, connected to its view model. [padding] is the room the bars and the dock take up. */
@Composable
fun HomeScreen(viewModel: HomeViewModel, padding: PaddingValues, links: HomeLinks, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val actions = remember(viewModel, links) {
        HomeActions(links.onSearch, links.onSettings, viewModel::togglePlay, links.onOpenQueue, links.onFindSong, links.onPlayNow, links.songs)
    }
    WhiteStatusBarIcons(active = ui.stage is HomeStage.Listening)
    HomeContent(ui, actions, padding, modifier)
}

/**
 * The song the queue is on, with its cover across the top, and what follows it; or, with nothing
 * queued, a question on the waterline and the way to Search. Below, the last songs played, if any.
 * It scrolls when it doesn't fit.
 */
@Composable
fun HomeContent(ui: HomeUiState, actions: HomeActions, padding: PaddingValues, modifier: Modifier = Modifier) {
    val direction = LocalLayoutDirection.current
    val top = padding.calculateTopPadding()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val heroHeight = min(HeroMost, maxHeight * HERO_SHARE)
        val lead = max(Space.XXLarge, maxHeight * WORDS_AT - top - AboveWords)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = padding.calculateStartPadding(direction),
                    end = padding.calculateEndPadding(direction),
                    bottom = padding.calculateBottomPadding(),
                ),
        ) {
            when (val stage = ui.stage) {
                is HomeStage.Listening -> {
                    ListeningHero(stage, ui.greeting, heroHeight, top, actions)
                    stage.next?.let { next ->
                        Spacer(Modifier.height(UpNextGap))
                        UpNextSection(next, actions.onOpenQueue)
                    }
                }
                HomeStage.Empty, HomeStage.Loading -> {
                    Spacer(Modifier.height(top + Space.Small))
                    HomeTop(onCover = false, onSearch = actions.onSearch, onSettings = actions.onSettings)
                    GreetingText(ui.greeting, onCover = false, modifier = Modifier.padding(top = 22.dp))
                    if (stage == HomeStage.Loading) {
                        LoadingCover(heroHeight - top - AboveWords, Modifier.padding(top = Space.XLarge))
                    } else {
                        EmptyHome(lead, actions.onFindSong)
                    }
                }
            }
            if (ui.recent.isNotEmpty() && actions.songs != null && ui.stage != HomeStage.Loading) {
                HomeRecent(ui.recent, actions.onPlayNow, actions.songs, Modifier.padding(top = RecentGap))
            }
        }
    }
}

private val HeroMost = 400.dp
private const val HERO_SHARE = 0.52f
private val UpNextGap = 12.dp
private val RecentGap = 28.dp

/** The question stands about a third of the way down, as in the specification. */
private const val WORDS_AT = 0.32f

/** The search row and the greeting above the words. */
private val AboveWords: Dp = 102.dp

private val PreviewActions = HomeActions({}, {}, {}, {}, {})
private val PreviewGreeting = Greeting(DayOfWeek.THURSDAY, DayPart.NIGHT)

@Preview
@Composable
private fun ListeningPreview() = OpenTuneTheme {
    val song = { id: String, title: String -> HomeSong(SongId(id), title, "Low Signal", null) }
    HomeContent(
        HomeUiState(
            PreviewGreeting,
            HomeStage.Listening(
                song("a", "Night Bus Home"),
                NowState.Paused(98.seconds),
                HomeNext.InOrder(listOf(song("b", "Hollow"), song("c", "Undertow"), song("d", "Rosewater")), 5),
            ),
        ),
        PreviewActions,
        PaddingValues(top = 24.dp),
    )
}

@Preview
@Composable
private fun EmptyPreview() = OpenTuneTheme(darkTheme = false) {
    HomeContent(HomeUiState(PreviewGreeting, HomeStage.Empty), PreviewActions, PaddingValues(top = 24.dp))
}
