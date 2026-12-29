package com.opentune.app.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.opentune.app.R
import com.opentune.app.ui.components.LocalPlayingFormat
import com.opentune.app.ui.feature.importing.FileImportViewModel
import com.opentune.app.ui.feature.importing.ImportRoute
import com.opentune.app.ui.feature.importing.ImportViewModel
import com.opentune.app.ui.feature.library.LibraryActionsViewModel
import com.opentune.app.ui.feature.library.PlaylistPicker
import com.opentune.app.ui.feature.library.text
import com.opentune.app.ui.feature.lyrics.LyricsActions
import com.opentune.app.ui.feature.lyrics.LyricsViewModel
import com.opentune.app.ui.feature.nowplaying.NowPlayingActions
import com.opentune.app.ui.feature.nowplaying.NowPlayingScreen
import com.opentune.app.ui.feature.nowplaying.PlayerSheetState
import com.opentune.app.ui.feature.nowplaying.rememberPlayerSheetState
import com.opentune.app.ui.feature.player.PlayerViewModel
import com.opentune.app.ui.feature.player.text
import com.opentune.app.ui.feature.queue.QueueActions
import com.opentune.app.ui.feature.search.SearchViewModel
import com.opentune.app.ui.feature.search.text
import com.opentune.app.ui.feature.update.TellsOfUpdates
import com.opentune.app.ui.feature.update.UpdateViewModel
import com.opentune.app.ui.navigation.DownloadsRoute
import com.opentune.app.ui.navigation.ImportPlaylistRoute
import com.opentune.app.ui.navigation.LibraryRoute
import com.opentune.app.ui.navigation.NavMotion
import com.opentune.app.ui.navigation.OpenTuneNavHost
import com.opentune.app.ui.navigation.RecentlyPlayedRoute
import com.opentune.app.ui.navigation.ScreenLinks
import com.opentune.app.ui.navigation.SearchRoute
import com.opentune.app.ui.navigation.TopLevelDestination
import com.opentune.app.ui.navigation.isLibraryPage
import com.opentune.app.ui.navigation.isPageWithoutDock
import com.opentune.app.ui.navigation.ownTab
import com.opentune.app.ui.shell.AppShell
import com.opentune.app.ui.shell.DockActions
import com.opentune.app.ui.theme.OpenTuneTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The whole app: connects the view models and the tabs to the [AppShell]. */
@Composable
fun OpenTuneApp(
    player: PlayerViewModel,
    search: SearchViewModel,
    library: LibraryActionsViewModel,
    lyrics: LyricsViewModel,
    imports: ImportViewModel,
    files: FileImportViewModel,
    updates: UpdateViewModel,
    modifier: Modifier = Modifier,
    spoken: String? = null,
    onSpokenSearched: () -> Unit = {},
    /** A link shared from another app. */
    shared: String? = null,
    onSharedOpened: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val playing by player.ui.collectAsStateWithLifecycle()
    val progress = player.progress.collectAsStateWithLifecycle()
    val light by player.light.collectAsStateWithLifecycle()
    val output by player.outputDevice.collectAsStateWithLifecycle()
    val volume by player.mediaVolume.collectAsStateWithLifecycle()
    val queue by player.queue.collectAsStateWithLifecycle()
    val words by lyrics.ui.collectAsStateWithLifecycle()
    val messages = remember { SnackbarHostState() }
    val sheet = rememberPlayerSheetState()
    val effects = OpenTuneTheme.effects
    val scope = rememberCoroutineScope()
    RefreshOutputWhenBack(player)
    LaunchedEffect(lyrics, sheet.isOpen) { lyrics.setPlayerOpen(sheet.isOpen) }
    ShowMessages(
        remember(player, search, library, navController, sheet, effects) {
            val openDownloads: () -> Unit = {
                navController.navigateToDownloads()
                scope.launch { sheet.close(effects) }
            }
            merge(
                player.messages.map { Arriving(it::text) },
                search.messages.map { Arriving(it::text) },
                library.messages.map { if (it.leadsToDownloads) Arriving(it::text, openDownloads, R.string.message_view) else Arriving(it::text, it.undo) },
            )
        },
        messages,
    )
    OffersUndo(player, messages)
    ChoosesPlaylist(library)
    SearchesWhatWasSaid(spoken, backStackEntry != null, search, navController, sheet, onSpokenSearched)
    OpensWhatWasShared(shared, backStackEntry != null, imports, files, navController, sheet, onSharedOpened)
    // The tab whose stack is on screen. A tab's own screen says which; a page opened inside a tab (a
    // mood, an album) keeps the tab it was opened from, and a press on a tab chooses it at once.
    var chosenTab by rememberSaveable { mutableStateOf(TopLevelDestination.HOME) }
    val shownTab = backStackEntry?.destination?.ownTab() ?: chosenTab
    LaunchedEffect(shownTab) { chosenTab = shownTab }
    val motion = remember { NavMotion() }
    LaunchedEffect(backStackEntry) { backStackEntry?.let { motion.belongs(it.id, shownTab) } }

    val format = player.sound.format.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalPlayingFormat provides remember(format) { { format.value } }) {
        AppShell(
            player = playing,
            progress = remember(progress) { { progress.value.fraction } },
            light = light,
            tab = shownTab,
            actions = remember(player, navController, sheet, effects) {
                DockActions(
                    onTab = { tab ->
                        chosenTab = tab
                        if (tab == TopLevelDestination.SEARCH) openSearch(navController, search) else navController.navigateToTopLevel(tab)
                    },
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
                    actions = remember(player, search, library, navController, sheet, effects) {
                        nowPlayingActions(player, search, library, navController, closePlayer = { scope.launch { sheet.close(effects) } })
                    },
                    sheet = sheet,
                    queue = queue,
                    queueActions = remember(player, navController, sheet, effects) {
                        queueActions(player, navController, closePlayer = { scope.launch { sheet.close(effects) } })
                    },
                    lyrics = words,
                    lyricsActions = remember(lyrics) { LyricsActions(lyrics::moment, lyrics::retry, lyrics::shiftWords) },
                    volume = volume,
                )
            },
        ) { padding ->
            val links = remember(navController, sheet, effects) {
                ScreenLinks(
                    onTab = navController::navigateToTopLevel,
                    onOpenQueue = {
                        scope.launch { sheet.openWithQueue(effects) }
                    },
                    onSearch = navController::navigateToSearch,
                    onRecentlyPlayed = navController::navigateToRecentlyPlayed,
                )
            }
            OpenTuneNavHost(navController, search, library, imports, files, updates, padding.withDock, links, motion = motion, pagePadding = padding.withoutDock)
            TellsOfUpdates(updates, holdBack = sheet.isOpen)
        }
    }
}

/** The player's controls, and the two that leave it: Search for this artist, and Clear queue (which returns to Home). */
private fun nowPlayingActions(
    player: PlayerViewModel,
    search: SearchViewModel,
    library: LibraryActionsViewModel,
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
    onVolume = player::setVolume,
    saving = library,
    sound = player.sound,
    onSearchArtist = { artist ->
        search.searchFor(artist)
        closePlayer()
        navController.navigateToSearch()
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
        navController.navigateToSearch()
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
        val undone = messages.showWithAction(resources.getString(R.string.message_removed_from_queue, song.title), resources.getString(R.string.message_undo), accessibility)
        if (undone) player.undoRemoval(song) else player.commitRemoval()
    }
}

/** Shows [message] with [action] for five seconds, or longer where Android asks for it. True if it was pressed. */
private suspend fun SnackbarHostState.showWithAction(message: String, action: String, accessibility: AccessibilityManager?): Boolean =
    coroutineScope {
        val wait = accessibility?.calculateRecommendedTimeoutMillis(UNDO_MILLIS, containsControls = true) ?: UNDO_MILLIS
        val answer = async { showSnackbar(message, action, duration = SnackbarDuration.Indefinite) }
        val result = withTimeoutOrNull(wait) { answer.await() }
        if (result == null) answer.cancel()
        result == SnackbarResult.ActionPerformed
    }

/** Opens Search with the [words] somebody said to the phone, once there is a screen to open it from. */
@Composable
private fun SearchesWhatWasSaid(
    words: String?,
    ready: Boolean,
    search: SearchViewModel,
    navController: NavHostController,
    sheet: PlayerSheetState,
    onSearched: () -> Unit,
) {
    val effects = OpenTuneTheme.effects
    LaunchedEffect(words, ready) {
        if (words == null || !ready) return@LaunchedEffect
        search.searchFor(words)
        navController.navigateToSearch()
        sheet.close(effects)
        onSearched()
    }
}

/** Opens the import page on the Library's tab for a [link] shared from another app. */
@Composable
private fun OpensWhatWasShared(
    link: String?,
    ready: Boolean,
    imports: ImportViewModel,
    files: FileImportViewModel,
    navController: NavHostController,
    sheet: PlayerSheetState,
    onOpened: () -> Unit,
) {
    val effects = OpenTuneTheme.effects
    LaunchedEffect(link, ready) {
        if (link == null || !ready) return@LaunchedEffect
        files.setRoute(ImportRoute.LINK)
        imports.open(link)
        navController.navigateToTopLevel(TopLevelDestination.LIBRARY)
        navController.navigate(ImportPlaylistRoute) { launchSingleTop = true }
        sheet.close(effects)
        onOpened()
    }
}

private const val UNDO_MILLIS = 5_000L

/** The playlist picker, over whatever is on screen, for a song whose menu asked for it. */
@Composable
private fun ChoosesPlaylist(library: LibraryActionsViewModel) {
    val song by library.songToPlace.collectAsStateWithLifecycle()
    song?.let { placing ->
        val playlists by library.choices.collectAsStateWithLifecycle()
        PlaylistPicker(
            playlists = playlists,
            onChoose = { library.addToPlaylist(it, placing) },
            onCreate = { library.createPlaylist(it, placing) },
            onDismiss = library::stopChoosing,
        )
    }
}

/** A message on its way to the screen, and what its button does, if it has one: take back what it tells of, or show it. */
private class Arriving(val text: (Resources) -> String, val act: (() -> Unit)? = null, @param:StringRes val action: Int = R.string.message_undo)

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
private fun ShowMessages(arriving: Flow<Arriving>, messages: SnackbarHostState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resources = LocalResources.current
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(lifecycle, arriving, messages, resources, accessibility) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            arriving.collectLatest { message ->
                val act = message.act
                if (act == null) {
                    messages.showSnackbar(message.text(resources))
                } else if (messages.showWithAction(message.text(resources), resources.getString(message.action), accessibility)) {
                    act()
                }
            }
        }
    }
}

/**
 * Switches tabs while keeping one back stack per tab and avoiding duplicate copies. Pressing Library
 * on one of its own pages goes back to the Library itself.
 */
private fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    if (destination == TopLevelDestination.LIBRARY && isLibraryPage(currentDestination) && popBackStack(LibraryRoute, inclusive = false)) {
        return
    }
    navigateKeepingStacks(destination.route)
}

/** Search, a tab with a back stack of its own. */
private fun NavHostController.navigateToSearch() = navigateKeepingStacks(SearchRoute)

/** The whole of Recently played, on the Library's tab, so Back leads to the Library. */
private fun NavHostController.navigateToRecentlyPlayed() {
    navigateToTopLevel(TopLevelDestination.LIBRARY)
    navigate(RecentlyPlayedRoute) { launchSingleTop = true }
}

/** The downloads, on the Library's tab, so Back leads to the Library. */
private fun NavHostController.navigateToDownloads() {
    navigateToTopLevel(TopLevelDestination.LIBRARY)
    navigate(DownloadsRoute) { launchSingleTop = true }
}

private fun NavHostController.navigateKeepingStacks(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/**
 * The Search tab: Search as it was left, with what was found before. Pressed again there, it
 * puts the keyboard up.
 */
private fun openSearch(navController: NavHostController, search: SearchViewModel) {
    val there = navController.currentDestination?.hasRoute(SearchRoute::class) == true
    if (there) search.startTyping()
    if (!there) navController.navigateToSearch()
}
