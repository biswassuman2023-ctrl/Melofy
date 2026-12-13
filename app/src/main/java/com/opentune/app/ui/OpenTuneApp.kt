package com.opentune.app.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.platform.LocalAccessibilityManager
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import com.opentune.app.R
import com.opentune.app.ui.feature.queue.QueueActions
import android.content.res.Resources
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.opentune.app.ui.feature.nowplaying.NowPlayingActions
import com.opentune.app.ui.feature.nowplaying.NowPlayingScreen
import com.opentune.app.ui.feature.nowplaying.rememberPlayerSheetState
import com.opentune.app.ui.feature.player.PlayerViewModel
import com.opentune.app.ui.feature.player.text
import com.opentune.app.ui.feature.search.SearchViewModel
import com.opentune.app.ui.feature.search.text
import com.opentune.app.ui.navigation.OpenTuneNavHost
import com.opentune.app.ui.navigation.ScreenLinks
import com.opentune.app.ui.navigation.isPageWithoutDock
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.shell.AppShell
import com.opentune.app.ui.shell.DockActions
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch

/** The whole app: connects the view models and the tabs to the [AppShell]. */
@Composable
fun OpenTuneApp(player: PlayerViewModel, search: SearchViewModel, modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val playing by player.ui.collectAsStateWithLifecycle()
    val progress = player.progress.collectAsStateWithLifecycle()
    val light by player.light.collectAsStateWithLifecycle()
    val output by player.outputDevice.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()
    val messages = remember { SnackbarHostState() }
    val sheet = rememberPlayerSheetState()
    val effects = OpenTuneTheme.effects
    val scope = rememberCoroutineScope()
    RefreshOutputWhenBack(player)
    ShowMessages(remember(player, search) { merge(player.messages.map { it::text }, search.messages.map { it::text }) }, messages)
    OffersUndo(player, messages)

    AppShell(
        player = playing,
        progress = remember(progress) { { progress.value.fraction } },
        light = light,
        tab = backStackEntry?.destination?.toTopLevelDestination(),
        actions = remember(player, navController, sheet, effects) {
            DockActions(
                onTab = navController::navigateToTopLevel,
                onTogglePlay = player::togglePlay,
                onNext = player::next,
                onOpen = { scope.launch { sheet.open(effects) } },
            )
        },
        messages = messages,
        modifier = modifier,
        withDock = !isPageWithoutDock(backStackEntry?.destination),
        sheet = sheet,
        nowPlaying = {
            NowPlayingScreen(
                player = playing,
                progress = remember(progress) { { progress.value } },
                light = light,
                output = output,
                actions = remember(player, search, navController, sheet, effects) {
                    nowPlayingActions(player, search, navController, closePlayer = { scope.launch { sheet.close(effects) } })
                },
                sheet = sheet,
                queue = queue,
                queueActions = remember(player, navController, sheet, effects) {
                    queueActions(player, navController, closePlayer = { scope.launch { sheet.close(effects) } })
                },
            )
        },
    ) { padding ->
        val links = remember(navController, sheet, effects) {
            ScreenLinks(
                onTab = navController::navigateToTopLevel,
                onOpenQueue = {
                    scope.launch { sheet.openWithQueue(effects) }
                },
            )
        }
        OpenTuneNavHost(navController, search, padding, links)
    }
}

/** The player's controls, and the two that leave it: Search for this artist, and Clear queue (which returns to Home). */
private fun nowPlayingActions(
    player: PlayerViewModel,
    search: SearchViewModel,
    navController: NavHostController,
    closePlayer: () -> Unit,
) = NowPlayingActions(
    onClose = closePlayer,
    onTogglePlay = player::togglePlay,
    onPrevious = player::previous,
    onNext = player::next,
    onShuffle = player::toggleShuffle,
    onRepeat = player::cycleRepeat,
    onSeek = player::seekTo,
    onOutput = player::openOutputPicker,
    onSearchArtist = { artist ->
        search.searchFor(artist)
        closePlayer()
        navController.navigateToTopLevel(TopLevelDestination.SEARCH)
    },
    onClearQueue = {
        player.clearQueue()
        closePlayer()
        navController.navigateToTopLevel(TopLevelDestination.HOME)
    },
)

private fun queueActions(player: PlayerViewModel, navController: NavHostController, closePlayer: () -> Unit) = QueueActions(
    onPlay = player::playFromQueue,
    onPlayNext = player::playNextFromQueue,
    onMove = player::moveInQueue,
    onRemove = player::removeFromQueue,
    onShuffle = player::toggleShuffle,
    onRepeat = player::cycleRepeat,
    onClearQueue = {
        player.clearQueue()
        closePlayer()
        navController.navigateToTopLevel(TopLevelDestination.HOME)
    },
    onFindSong = {
        closePlayer()
        navController.navigateToTopLevel(TopLevelDestination.SEARCH)
    },
    onLeave = player::commitRemoval,
)

/**
 * A song taken out of the queue is named with Undo for five seconds (longer for people who have
 * told Android they need more time). When the message goes without Undo, the song leaves playback.
 */
@Composable
private fun OffersUndo(player: PlayerViewModel, messages: SnackbarHostState) {
    val removal by player.removal.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(removal) {
        val song = removal ?: return@LaunchedEffect
        val wait = accessibility?.calculateRecommendedTimeoutMillis(UNDO_MILLIS, containsControls = true) ?: UNDO_MILLIS
        val answer = async {
            messages.showSnackbar(
                message = resources.getString(R.string.message_removed_from_queue, song.title),
                actionLabel = resources.getString(R.string.message_undo),
                duration = SnackbarDuration.Indefinite,
            )
        }
        val result = withTimeoutOrNull(wait) { answer.await() }
        if (result == null) answer.cancel()
        if (result == SnackbarResult.ActionPerformed) player.undoRemoval(song) else player.commitRemoval()
    }
}

private const val UNDO_MILLIS = 5_000L

/**
 * Android says nothing when the output changes between devices already connected, so the device is
 * read again whenever Melofy comes back to the front or its window gets focus back (the output
 * picker is a window over it).
 */
@Composable
private fun RefreshOutputWhenBack(player: PlayerViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) player.refreshOutput() }
    LaunchedEffect(lifecycle, player) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { player.refreshOutput() }
    }
}

/** Shows [arriving] messages while the app is on screen; a newer one takes the place of an older. */
@Composable
private fun ShowMessages(arriving: Flow<(Resources) -> String>, messages: SnackbarHostState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resources = LocalResources.current
    LaunchedEffect(lifecycle, arriving, messages, resources) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            arriving.collectLatest { messages.showSnackbar(it(resources)) }
        }
    }
}

private fun NavDestination.toTopLevelDestination(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { destination ->
        hierarchy.any { it.hasRoute(destination.route::class) }
    }

/** Switches tabs while keeping one back stack per tab and avoiding duplicate copies. */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
